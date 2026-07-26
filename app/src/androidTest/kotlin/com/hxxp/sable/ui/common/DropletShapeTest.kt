package com.hxxp.sable.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * A pixel-level regression test for the droplet GEOMETRY.
 *
 * Every other test in this feature would still pass if [dropletPath] silently produced a rectangle, a
 * circle, or an upside-down teardrop — they only assert that labels and selected state are correct. This
 * one reads the rendered pixels and checks the shape's defining property: the bottom is a full-width
 * bulb, the top is a narrow apex, and the top corners are therefore empty.
 *
 * `captureToImage()` works here because `createComposeRule` renders without the FLAG_SECURE host
 * Activity — which is also why a plain `adb screenshot` of the running app comes back blank.
 */
@RunWith(AndroidJUnit4::class)
class DropletShapeTest {

    @get:Rule
    val rule = createComposeRule()

    /** A saturated tint nothing else on the test surface uses, so pixel matching is unambiguous. */
    private val tint = Color(0xFF00A0FF)

    private fun nearTint(c: Color): Boolean =
        abs(c.red - tint.red) < TOLERANCE && abs(c.green - tint.green) < TOLERANCE && abs(c.blue - tint.blue) < TOLERANCE

    @Test
    fun dropletIsATeardrop_bulbAtBottom_apexAtTop() {
        rule.setContent {
            SableTheme {
                // Tag the DROPLET itself, not a padded wrapper: the sampled rows are fractions of the
                // shape's own height, so any padding would shift them off the shape entirely.
                Box(Modifier.background(MaterialTheme.colorScheme.surface).padding(8.dp)) {
                    Droplet(tint = tint, modifier = Modifier.testTag(TAG))
                }
            }
        }

        val pixels = rule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        val w = pixels.width
        val h = pixels.height

        fun rowFilledFraction(y: Int): Float {
            var hits = 0
            for (x in 0 until w) if (nearTint(pixels[x, y])) hits++
            return hits.toFloat() / w
        }

        // The bulb: a row near the bottom must be substantially filled across its width.
        val bulbRow = (h * 0.80f).toInt()
        assertTrue(
            "expected a wide bulb near the bottom, filled fraction was ${rowFilledFraction(bulbRow)}",
            rowFilledFraction(bulbRow) > 0.4f,
        )

        // The apex: a row near the top must be far narrower than the bulb — this is what distinguishes a
        // teardrop from a circle or a rectangle.
        val apexRow = (h * 0.12f).toInt()
        assertTrue(
            "expected a narrow apex near the top (apex=${rowFilledFraction(apexRow)}, " +
                "bulb=${rowFilledFraction(bulbRow)})",
            rowFilledFraction(apexRow) < rowFilledFraction(bulbRow) * 0.6f,
        )

        // Orientation: the point is at the TOP. If the path were flipped, this would invert.
        assertTrue(
            "droplet appears upside down",
            rowFilledFraction((h * 0.90f).toInt()) > rowFilledFraction((h * 0.05f).toInt()),
        )

        // The top corners must be empty — a filled rectangle would fail here even if the rows above passed.
        assertTrue("top-left corner should be empty", !nearTint(pixels[1, 1]))
        assertTrue("top-right corner should be empty", !nearTint(pixels[w - 2, 1]))
    }

    @Test
    fun dropletActuallyPaintsItsTint() {
        // Guards against a regression where the fill is dropped and only the outline stroke remains.
        rule.setContent {
            SableTheme {
                Box(Modifier.testTag(TAG).background(MaterialTheme.colorScheme.surface).padding(8.dp)) {
                    Droplet(tint = tint)
                }
            }
        }

        val pixels = rule.onNodeWithTag(TAG).captureToImage().toPixelMap()
        var hits = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) if (nearTint(pixels[x, y])) hits++
        assertTrue("droplet did not paint its tint anywhere", hits > 0)
    }

    private companion object {
        /** Per-channel tolerance, generous enough for anti-aliased edges. */
        const val TOLERANCE = 0.08f
        const val TAG = "droplet"
    }
}
