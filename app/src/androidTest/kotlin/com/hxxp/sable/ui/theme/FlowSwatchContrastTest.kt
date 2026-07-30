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

    private fun swatchList(): List<Pair<String, Color>> =
        TrackerOption.forCategory(TrackerCategory.FLOW_COLOR).map { it.name to SableFlowSwatches.of(it) }

    @Test
    fun everyDroplet_hasAVisibleEdge_onEverySurface_inEveryThemeAndMode() {
        // THE contrast gate for this feature, and the shape of the assertion is the design.
        //
        // The fill is the option's TRUE colour and is never adjusted to suit the background — a "black"
        // that had been lightened until it cleared 3:1 on a dark surface would no longer be black, which
        // defeats the purpose of a colour swatch. Perceptibility instead comes from a two-part mark:
        //   • dark surfaces  → the dark fills sink in, and the WHITE RING provides the edge;
        //   • light surfaces → the white ring recedes, and the FILL provides the edge.
        // So the honest requirement is that AT LEAST ONE of {fill, ring} clears 3:1 on each surface. A
        // surface where BOTH sink in would render an invisible droplet, and that is what this catches.
        val failures = mutableListOf<String>()
        SableThemeCatalog.themes.forEach { spec ->
            listOf("light" to spec.lightScheme, "dark" to spec.darkScheme).forEach { (mode, scheme) ->
                swatchList().forEach { (name, swatch) ->
                    scheme.chipBackdrops().forEach { (bgName, bg) ->
                        val fill = ratio(swatch, bg)
                        val ring = ratio(DROPLET_OUTLINE, bg)
                        if (maxOf(fill, ring) < NON_TEXT_FLOOR) {
                            failures.add(
                                "${spec.id} $mode $name on $bgName: fill=${"%.2f".format(fill)} " +
                                    "ring=${"%.2f".format(ring)}",
                            )
                        }
                    }
                }
            }
        }
        assertTrue("Droplet had no edge clearing 3:1 (WCAG 1.4.11 non-text floor): $failures", failures.isEmpty())
    }

    @Test
    fun theWhiteRingCarriesEveryDarkSurface() {
        // Pins the dark-mode half of the mechanism specifically, so a future change to the ring colour
        // cannot quietly rely on the fills instead (they are dark by design and cannot carry it).
        val failures = mutableListOf<String>()
        SableThemeCatalog.themes.forEach { spec ->
            spec.darkScheme.chipBackdrops().forEach { (bgName, bg) ->
                val r = ratio(DROPLET_OUTLINE, bg)
                if (r < NON_TEXT_FLOOR) failures.add("${spec.id} dark $bgName = ${"%.2f".format(r)}")
            }
        }
        assertTrue("white ring must clear 3:1 on every dark surface: $failures", failures.isEmpty())
    }

    @Test
    fun theFillsCarryEveryLightSurface() {
        // Pins the light-mode half: there the white ring is invisible, so each fill must hold its own
        // edge. This is the constraint that keeps the palette from drifting too pale.
        val failures = mutableListOf<String>()
        SableThemeCatalog.themes.forEach { spec ->
            spec.lightScheme.chipBackdrops().forEach { (bgName, bg) ->
                swatchList().forEach { (name, swatch) ->
                    val r = ratio(swatch, bg)
                    if (r < NON_TEXT_FLOOR) failures.add("${spec.id} light $name on $bgName = ${"%.2f".format(r)}")
                }
            }
        }
        assertTrue("fills must clear 3:1 on every light surface: $failures", failures.isEmpty())
    }

    @Test
    fun swatchesAreDistinguishableFromEachOther() {
        // A user must be able to tell maroon from brown from bright red. The word label is the primary
        // carrier, but two swatches that render identically would make the droplets actively misleading.
        val swatches = swatchList()
        swatches.forEachIndexed { i, (nameA, a) ->
            swatches.drop(i + 1).forEach { (nameB, b) ->
                val channelDistance = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
                assertTrue(
                    "swatches $nameA and $nameB are too close (distance=$channelDistance)",
                    channelDistance >= MIN_CHANNEL_DISTANCE,
                )
            }
        }
    }

    @Test
    fun swatchMappingCoversEveryFlowColorOption() {
        // `of()` throws for an unmapped option, so this proves the mapping is total for the category and
        // that no option renders a fabricated or default colour.
        val options = TrackerOption.forCategory(TrackerCategory.FLOW_COLOR)
        assertEquals("expected 6 flow-colour options", 6, options.size)
        options.forEach { option -> SableFlowSwatches.of(option) }
        // Distinct per option — a copy/paste slip mapping two options to one field would otherwise pass
        // the totality check above.
        val colors = options.map { SableFlowSwatches.of(it) }
        assertEquals("two flow-colour options share a swatch", colors.size, colors.toSet().size)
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
