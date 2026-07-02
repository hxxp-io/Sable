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
@Composable
fun SableTheme(
    themeId: String? = null,
    darkMode: DarkModePref = DarkModePref.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (darkMode) {
        DarkModePref.SYSTEM -> isSystemInDarkTheme()
        DarkModePref.LIGHT -> false
        DarkModePref.DARK -> true
    }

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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SableTypography,
        content = content,
    )
}
