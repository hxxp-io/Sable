package com.hxxp.sable.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.hxxp.sable.data.db.entity.DarkModePref

/**
 * The app-level theme (UX-UI-GUIDE.md §4). Resolves a [ColorScheme] from the user's stored preference
 * and hands it to [MaterialTheme]; because every screen references semantic roles, the whole UI
 * re-themes from this one place the instant the preference changes.
 *
 * @param themeId      selected palette id (see [SableThemeCatalog]); null/unknown → the default "Sable".
 * @param darkMode     light / dark / follow-system.
 * @param dynamicColor Material You (Android 12+). OFF by default per the brand so Sable's identity is
 *                     intentional on every device; there is always a bundled static fallback.
 */
/**
 * The app's RESOLVED dark/light, honouring the user override (LIGHT/DARK) or the system (SYSTEM).
 * Shared by [SableTheme] and the host Activity (so the system-bar icon contrast follows the app theme,
 * not just the OS setting).
 */
@Composable
fun isAppInDarkTheme(darkMode: DarkModePref): Boolean = when (darkMode) {
    DarkModePref.SYSTEM -> isSystemInDarkTheme()
    DarkModePref.LIGHT -> false
    DarkModePref.DARK -> true
}

@Composable
fun SableTheme(
    themeId: String? = null,
    darkMode: DarkModePref = DarkModePref.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = isAppInDarkTheme(darkMode)

    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> {
            val spec = SableThemeCatalog.byId(themeId)
            if (darkTheme) spec.darkScheme else spec.lightScheme
        }
    }

    // NOTE: the flow-colour swatches (FlowSwatches.kt) are deliberately NOT provided here. They depict
    // real-world observations, so they are identical in light and dark and independent of the selected
    // palette — there is nothing for the theme to resolve. UI code reads them via LocalFlowSwatches,
    // whose default IS the shipped set.
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SableTypography,
        content = content,
    )
}
