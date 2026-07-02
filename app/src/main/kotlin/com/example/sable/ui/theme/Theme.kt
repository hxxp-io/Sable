package com.example.sable.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * The app-level theme (UX-UI-GUIDE.md §4). Selects a [ColorScheme] and hands it to [MaterialTheme];
 * because every screen references semantic roles, the whole UI re-themes from this one place.
 *
 * @param darkTheme    light/dark selection; defaults to the system setting ([isSystemInDarkTheme]).
 *                     A user light/dark/system override + the curated palette picker are a later phase
 *                     (this signature is the seam for them).
 * @param dynamicColor Material You (Android 12+). Per the brand, this is OFF by default so Sable's
 *                     warm-neutral identity is intentional on every device; the app always has a
 *                     bundled static fallback so it never depends on the wallpaper.
 */
@Composable
fun SableTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> SableDarkColorScheme
        else -> SableLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SableTypography,
        content = content,
    )
}
