package com.hxxp.sable.ui.home

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import com.hxxp.sable.ui.theme.SableTheme
import com.hxxp.sable.ui.theme.SableThemeCatalog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 4 / Task 1 verification: the cycle graphic must render (bands + markers + labels) in EVERY
 * palette and both light/dark without crashing. We can't screenshot the live app (FLAG_SECURE), but the
 * Compose test harness renders the composable off-window, so [captureToImage] works and lets us assert a
 * non-empty render per theme × mode.
 */
@RunWith(AndroidJUnit4::class)
class CycleWheelRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = 20_000L
    private val state = HomeUiState(
        loading = false, hasAnyData = true, cycleDay = 12, bleedingToday = BleedingToday.NONE,
        currentPeriodId = null, todayFlow = null, todayEpochDay = today,
        prediction = NextPeriodPrediction(
            likelyStartEpochDay = today + 16, earliestStartEpochDay = today + 14, latestStartEpochDay = today + 18,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        ),
        phase = CyclePhaseCalculator.estimate(12, false, 28),
    )

    // setContent may be called only once per test, so the palette is driven by state and mutated in-loop.
    private var themeId by mutableStateOf(SableThemeCatalog.DEFAULT_ID)
    private var mode by mutableStateOf(DarkModePref.LIGHT)

    @Composable
    private fun Wheel() {
        SableTheme(themeId = themeId, darkMode = mode) {
            CycleWheelCard(state, modifier = Modifier.testTag("wheel").width(360.dp))
        }
    }

    @Test
    fun rendersInEveryThemeAndMode() {
        rule.setContent { Wheel() }
        SableThemeCatalog.themes.forEach { theme ->
            listOf(DarkModePref.LIGHT, DarkModePref.DARK).forEach { m ->
                rule.runOnUiThread { themeId = theme.id; mode = m }
                rule.waitForIdle()
                // Bitmap is produced (non-empty) → the whole graphic laid out & drew without throwing.
                val img = rule.onNodeWithTag("wheel").captureToImage().asAndroidBitmap()
                assertTrue("empty render for ${theme.id}/$m", img.width > 0 && img.height > 0)
            }
        }
    }

    @Test
    fun footnotesLayOutAndDrawAtDefaultAndDoubleFontScale_withoutTruncating() {
        // The fine-print caption carries a hard line break, so it is GUARANTEED to be at least two lines
        // — and the footnotes sit in [CycleScreen]'s non-scrolling region. UX-UI-GUIDE §2 forbids
        // clipping or truncation at raised font scales, and nothing else in the suite renders
        // [CycleFootnotes] at all. Doubling the font scale must grow the block, never truncate it.
        var scale by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = scale),
            ) {
                SableTheme {
                    CycleFootnotes(state, modifier = Modifier.testTag("footnotes").width(360.dp))
                }
            }
        }

        val atDefault = rule.onNodeWithTag("footnotes").getUnclippedBoundsInRoot()
        val imgDefault = rule.onNodeWithTag("footnotes").captureToImage().asAndroidBitmap()
        assertTrue("empty footnote render at fontScale 1.0", imgDefault.width > 0 && imgDefault.height > 0)

        rule.runOnUiThread { scale = 2f }
        rule.waitForIdle()

        val atDouble = rule.onNodeWithTag("footnotes").getUnclippedBoundsInRoot()
        val imgDouble = rule.onNodeWithTag("footnotes").captureToImage().asAndroidBitmap()
        assertTrue("empty footnote render at fontScale 2.0", imgDouble.width > 0 && imgDouble.height > 0)
        // Growing (not staying put) is the evidence the text re-flowed instead of being clipped to a
        // fixed height — the Text carries no maxLines, so a capped height would mean lost words.
        assertTrue(
            "footnotes must grow with the font scale, not truncate (1.0=${atDefault.height}, 2.0=${atDouble.height})",
            atDouble.height > atDefault.height,
        )
    }

    @Test
    fun wordiestCentreStates_layoutAndDrawWithBoundedCentreText() {
        // Regression for the centre-text-over-the-ring defect: the two wordiest centre states ("due any
        // day" and the R4 method state) must lay out and draw with the centre block width-bounded to the
        // ring's inner hole (it wraps instead of reaching the stroke). A crash or measure error here is
        // the failure signal; the bound itself is geometry inside the canvas, invisible to semantics.
        var s by mutableStateOf(
            state.copy(
                cycleDay = 28,
                prediction = state.prediction!!.copy(
                    likelyStartEpochDay = today,
                    earliestStartEpochDay = today - 2,
                    latestStartEpochDay = today + 3,
                ),
                phase = CyclePhaseCalculator.estimate(28, false, 28),
            ),
        )
        rule.setContent {
            SableTheme { CycleWheelCard(s, modifier = Modifier.testTag("wheel").width(360.dp)) }
        }
        val anyDay = rule.onNodeWithTag("wheel").captureToImage().asAndroidBitmap()
        assertTrue("empty render for the due-now state", anyDay.width > 0 && anyDay.height > 0)

        rule.runOnUiThread {
            s = state.copy(prediction = null, phase = null, noForecast = NoForecast.METHOD_HAS_NO_RHYTHM)
        }
        rule.waitForIdle()
        val method = rule.onNodeWithTag("wheel").captureToImage().asAndroidBitmap()
        assertTrue("empty render for the method state", method.width > 0 && method.height > 0)
    }
}
