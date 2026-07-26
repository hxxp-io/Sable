package com.hxxp.sable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The contrast + distinguishability gate for the flow-colour droplet swatches — the sibling of
 * [ThemeContrastTest], using the same authoritative on-device WCAG maths.
 *
 * Droplets are non-text marks, so the applicable floor is **3:1** (WCAG 1.4.11), and it must hold on
 * every surface a chip can sit on, in all 9 palettes × light/dark. Because [FlowSwatches] deliberately
 * does NOT follow the palette, a future accent or `SURFACE_TINT` change could quietly slide a surface
 * toward a fixed swatch — this test is what catches that.
 *
 * Note the swatch fill is not the *only* legibility guarantee (every droplet is also stroked with
 * `outline`, and the option's word label always accompanies it), but the fill should still clear the bar
 * on its own rather than leaning on the stroke.
 */
@RunWith(AndroidJUnit4::class)
class FlowSwatchContrastTest {

    private fun channel(c: Double): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red.toDouble()) + 0.7152 * channel(color.green.toDouble()) + 0.0722 * channel(color.blue.toDouble())

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a) + 0.05
        val lb = luminance(b) + 0.05
        return max(la, lb) / min(la, lb)
    }

    /** Every surface fill a droplet chip can realistically sit on, after the per-theme surface tint. */
    private fun ColorScheme.chipBackdrops(): List<Pair<String, Color>> = listOf(
        "surface" to surface,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHighest" to surfaceContainerHighest,
        // The selected FilterChip fills with secondaryContainer, so the droplet sits on that too.
        "secondaryContainer" to secondaryContainer,
    )

    private fun swatchesOf(swatches: FlowSwatches): List<Pair<String, Color>> =
        TrackerOption.forCategory(TrackerCategory.FLOW_COLOR).map { it.name to swatches.of(it) }

    @Test
    fun everySwatch_clearsNonTextContrastFloor_inEveryThemeAndMode() {
        val failures = mutableListOf<String>()
        SableThemeCatalog.themes.forEach { spec ->
            listOf(
                Triple("light", spec.lightScheme, flowSwatchesFor(dark = false)),
                Triple("dark", spec.darkScheme, flowSwatchesFor(dark = true)),
            ).forEach { (mode, scheme, swatches) ->
                swatchesOf(swatches).forEach { (name, swatch) ->
                    scheme.chipBackdrops().forEach { (bgName, bg) ->
                        val r = ratio(swatch, bg)
                        if (r < NON_TEXT_FLOOR) {
                            failures.add("${spec.id} $mode $name on $bgName = ${"%.2f".format(r)}")
                        }
                    }
                }
            }
        }
        assertTrue("Droplet swatch below 3:1 (WCAG 1.4.11 non-text floor): $failures", failures.isEmpty())
    }

    @Test
    fun swatchesAreDistinguishableFromEachOther() {
        // A user must be able to tell maroon from brown from bright red. The word label is the primary
        // carrier, but two swatches that render identically would make the droplets actively misleading.
        // Luminance alone is a weak proxy for hue difference, so compare per-channel too.
        listOf(false, true).forEach { dark ->
            val swatches = swatchesOf(flowSwatchesFor(dark))
            swatches.forEachIndexed { i, (nameA, a) ->
                swatches.drop(i + 1).forEach { (nameB, b) ->
                    val channelDistance = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
                    assertTrue(
                        "swatches $nameA and $nameB are too close (dark=$dark, distance=$channelDistance)",
                        channelDistance >= MIN_CHANNEL_DISTANCE,
                    )
                }
            }
        }
    }

    @Test
    fun swatchMappingCoversEveryFlowColorOption() {
        // `of()` throws for an unmapped option, so this proves the mapping is total for the category and
        // that no option renders a fabricated or default colour.
        val options = TrackerOption.forCategory(TrackerCategory.FLOW_COLOR)
        assertEquals("expected 6 flow-colour options", 6, options.size)
        listOf(false, true).forEach { dark ->
            val swatches = flowSwatchesFor(dark)
            options.forEach { option -> swatches.of(option) }
            // Distinct instances per option — a copy/paste slip that mapped two options to one field
            // would otherwise pass the totality check above.
            val colors = options.map { swatches.of(it) }
            assertEquals("two flow-colour options share a swatch (dark=$dark)", colors.size, colors.toSet().size)
        }
    }

    @Test
    fun lightAndDarkSetsDiffer_soVeryDarkSwatchesStayVisible() {
        // The whole reason the token is a light/dark pair: a near-black droplet on the dark ramp, or a
        // pale pink on the light one, would be invisible.
        val light = flowSwatchesFor(dark = false)
        val dark = flowSwatchesFor(dark = true)
        TrackerOption.forCategory(TrackerCategory.FLOW_COLOR).forEach { option ->
            assertTrue(
                "$option must have distinct light/dark tones",
                light.of(option) != dark.of(option),
            )
        }
        // And the dark-mode tones must actually be lighter, or the pairing achieves nothing.
        TrackerOption.forCategory(TrackerCategory.FLOW_COLOR).forEach { option ->
            assertTrue(
                "$option dark tone must be lighter than its light tone",
                luminance(dark.of(option)) > luminance(light.of(option)),
            )
        }
    }

    private companion object {
        /** WCAG 2.2 SC 1.4.11 non-text contrast minimum. */
        const val NON_TEXT_FLOOR = 3.0

        /**
         * Minimum summed per-channel (0..1) difference between any two swatches. 0.12 keeps neighbouring
         * hues (bright red vs maroon, maroon vs brown) visibly apart without demanding a garish spread.
         * A UI-legibility threshold, not a clinical value.
         */
        const val MIN_CHANNEL_DISTANCE = 0.12f
    }
}
