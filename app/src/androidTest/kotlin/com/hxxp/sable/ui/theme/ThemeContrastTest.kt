package com.hxxp.sable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A DETERMINISTIC WCAG contrast gate over the ACTUAL rendered [ColorScheme] values of all 9 themes
 * (light + dark) — computed on the real colours AFTER the per-theme surface tint (Compose lerps in
 * Oklab, so this on-device computation is authoritative). Every text-on-fill pair must clear 4.5:1
 * (UX-UI-GUIDE.md §2, non-negotiable). If a future tint/accent change breaks contrast, this fails.
 */
@RunWith(AndroidJUnit4::class)
class ThemeContrastTest {

    private fun channel(c: Double): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red.toDouble()) + 0.7152 * channel(color.green.toDouble()) + 0.0722 * channel(color.blue.toDouble())

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a) + 0.05
        val lb = luminance(b) + 0.05
        return max(la, lb) / min(la, lb)
    }

    private fun ColorScheme.textPairs(): List<Triple<String, Color, Color>> = listOf(
        Triple("onPrimary/primary", onPrimary, primary),
        Triple("onPrimaryContainer/primaryContainer", onPrimaryContainer, primaryContainer),
        Triple("onSecondary/secondary", onSecondary, secondary),
        Triple("onSecondaryContainer/secondaryContainer", onSecondaryContainer, secondaryContainer),
        Triple("onTertiary/tertiary", onTertiary, tertiary),
        Triple("onTertiaryContainer/tertiaryContainer", onTertiaryContainer, tertiaryContainer),
        Triple("onError/error", onError, error),
        Triple("onErrorContainer/errorContainer", onErrorContainer, errorContainer),
        Triple("onBackground/background", onBackground, background),
        Triple("onSurface/surface", onSurface, surface),
        Triple("onSurfaceVariant/surfaceVariant", onSurfaceVariant, surfaceVariant),
        // onSurface is the body-text colour drawn on every *tinted* container/dim/bright fill (cards,
        // sheets, bottom bars, menus). Each fill is lerped toward primaryContainer independently, so
        // gate onSurface against all of them — otherwise a future tint/accent change to a container
        // role could dip below the floor undetected (defence-in-depth, per dual-validation).
        Triple("onSurface/surfaceContainerLowest", onSurface, surfaceContainerLowest),
        Triple("onSurface/surfaceContainerLow", onSurface, surfaceContainerLow),
        Triple("onSurface/surfaceContainer", onSurface, surfaceContainer),
        Triple("onSurface/surfaceContainerHigh", onSurface, surfaceContainerHigh),
        Triple("onSurface/surfaceContainerHighest", onSurface, surfaceContainerHighest),
        Triple("onSurface/surfaceDim", onSurface, surfaceDim),
        Triple("onSurface/surfaceBright", onSurface, surfaceBright),
    )

    @Test
    fun everyTheme_everyTextPair_meetsWcagBodyFloor() {
        val failures = mutableListOf<String>()
        SableThemeCatalog.themes.forEach { spec ->
            listOf("light" to spec.lightScheme, "dark" to spec.darkScheme).forEach { (mode, scheme) ->
                scheme.textPairs().forEach { (name, fg, bg) ->
                    val r = ratio(fg, bg)
                    if (r < 4.5) failures.add("${spec.id} $mode $name = ${"%.2f".format(r)}")
                }
            }
        }
        assertTrue("Contrast below 4.5:1 (WCAG floor): $failures", failures.isEmpty())
    }
}
