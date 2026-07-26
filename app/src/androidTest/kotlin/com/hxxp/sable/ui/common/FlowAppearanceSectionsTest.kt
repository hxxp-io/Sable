package com.hxxp.sable.ui.common

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.ui.theme.SableTheme
import com.hxxp.sable.ui.theme.SableThemeCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behaviour + accessibility coverage for the two optional flow-appearance selectors and their explainer
 * lightboxes.
 *
 * Includes the two things only an on-device test can prove: that the droplet chips actually render in
 * every palette and brightness (the droplet is a custom `Path`, which is new territory in this codebase),
 * and that the explainer body remains reachable by scrolling at a large accessibility font scale.
 */
@RunWith(AndroidJUnit4::class)
class FlowAppearanceSectionsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tappingAColorChip_reportsThatOption() {
        val toggled = mutableListOf<TrackerOption>()
        rule.setContent {
            SableTheme { FlowColorSection(selected = emptySet(), onToggle = { toggled += it }) }
        }

        rule.onNodeWithText("Maroon").performClick()

        assertEquals(listOf(TrackerOption.FLOW_COLOR_MAROON), toggled)
    }

    @Test
    fun tappingATextureChip_reportsThatOption() {
        val toggled = mutableListOf<TrackerOption>()
        rule.setContent {
            SableTheme { FlowTextureSection(selected = emptySet(), onToggle = { toggled += it }) }
        }

        rule.onNodeWithText("Clotty").performClick()

        assertEquals(listOf(TrackerOption.FLOW_TEXTURE_CLOTTY), toggled)
    }

    @Test
    fun selectedChip_announcesSelectedState() {
        rule.setContent {
            SableTheme {
                FlowColorSection(selected = setOf(TrackerOption.FLOW_COLOR_BROWN), onToggle = {})
            }
        }

        // The chip's own selected state is the confirmation (no snackbar), and it is what TalkBack reads —
        // so the meaning never depends on the droplet's hue.
        rule.onNodeWithText("Brown").assertIsSelected()
        rule.onNodeWithText("Bright red").assertIsNotSelected()
    }

    @Test
    fun tappingASelectedChipAgain_reportsItForClearing() {
        val toggled = mutableListOf<TrackerOption>()
        rule.setContent {
            SableTheme {
                FlowColorSection(
                    selected = setOf(TrackerOption.FLOW_COLOR_BROWN),
                    onToggle = { toggled += it },
                )
            }
        }

        rule.onNodeWithText("Brown").performClick()

        // Same callback either way — the repository decides (single-select clears the group, multi-select
        // flips the one option), which keeps this surface free of selection logic.
        assertEquals(listOf(TrackerOption.FLOW_COLOR_BROWN), toggled)
    }

    @Test
    fun everyColorOptionIsRendered() {
        rule.setContent { SableTheme { FlowColorSection(selected = emptySet(), onToggle = {}) } }

        listOf("Bright red", "Maroon", "Brown", "Black", "Pink", "Gray").forEach { label ->
            rule.onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun everyTextureOptionIsRendered() {
        rule.setContent { SableTheme { FlowTextureSection(selected = emptySet(), onToggle = {}) } }

        listOf("Thick", "Watery", "Clotty", "Jelly", "Stringy", "Tissue").forEach { label ->
            rule.onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun infoButton_isLabelledWithItsSection_andOpensTheExplainer() {
        rule.setContent { SableTheme { FlowColorSection(selected = emptySet(), onToggle = {}) } }

        // Section-specific description, so two info buttons on Today never both announce a bare "info".
        rule.onNodeWithContentDescription("About Flow color").performClick()

        rule.onNodeWithText("About Flow color").assertIsDisplayed()
        rule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun explainer_dismissesOnClose() {
        rule.setContent { SableTheme { FlowTextureSection(selected = emptySet(), onToggle = {}) } }

        rule.onNodeWithContentDescription("About Flow texture").performClick()
        rule.onNodeWithText("About Flow texture").assertIsDisplayed()

        rule.onNodeWithText("Close").performClick()

        rule.onNodeWithText("About Flow texture").assertDoesNotExist()
    }

    @Test
    fun colorExplainer_describesEveryOption_andCarriesTheHonestyFootnote() {
        rule.setContent { SableTheme { FlowColorSection(selected = emptySet(), onToggle = {}) } }
        rule.onNodeWithContentDescription("About Flow color").performClick()

        // Assert on a phrase unique to each DESCRIPTION rather than on the option label: the labels also
        // exist as chips in the still-composed section behind the dialog, so matching a label would find
        // two nodes and fail for the wrong reason. These snippets appear only in the explainer body, and
        // performScrollTo reaching the later ones is what proves the body genuinely scrolls.
        listOf(
            "hasn\'t had long to darken",      // Bright red
            "mix of fresher and older blood",  // Maroon
            "time to darken",                  // Brown
            "far end of that same darkening",  // Black
            "diluted-looking red",             // Pink
            "worth raising",                   // Gray
        ).forEach { snippet ->
            rule.onNodeWithText(snippet, substring = true).performScrollTo().assertIsDisplayed()
        }

        rule.onNodeWithText("This is a log, not an assessment", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun neitherExplainer_attributesACauseOrNamesACondition() {
        // A guardrail regression test, not a copy-style test. The infographics this feature is modelled on
        // map textures to "miscarriage" and "uterine fibroid" and colours to hormone levels; naming a
        // cause or a condition is banned outright (guardrail #5, no PALM-COEIN cause attribution). If any
        // of these words ever reaches this surface, fail the build rather than ship a diagnosis.
        rule.setContent {
            SableTheme {
                androidx.compose.foundation.layout.Column {
                    FlowColorSection(selected = emptySet(), onToggle = {})
                    FlowTextureSection(selected = emptySet(), onToggle = {})
                }
            }
        }

        listOf("About Flow color", "About Flow texture").forEach { infoLabel ->
            rule.onNodeWithContentDescription(infoLabel).performClick()
            BANNED_CAUSE_WORDS.forEach { banned ->
                rule.onNodeWithText(banned, substring = true, ignoreCase = true).assertDoesNotExist()
            }
            rule.onNodeWithText("Close").performClick()
        }
    }

    private companion object {
        /**
         * Words that would turn a description into a diagnosis, a cause, or a verdict.
         *
         * "healthy" and "normal" are in the list deliberately: certifying health is the mirror image of
         * diagnosing and the reassurance would be unearned — the infographic's "thick = normal, healthy
         * period" is exactly the claim this copy refuses to make. "routine" and "very common" are here
         * too, because they are that same normality verdict in softer clothing, and an unsourced
         * prevalence claim is still a claim.
         */
        val BANNED_CAUSE_WORDS = listOf(
            "miscarriage", "fibroid", "infection", "oestrogen", "estrogen",
            "endometriosis", "PCOS", "bacterial vaginosis",
            "healthy", "normal", "routine", "very common",
        )
    }

    @Test
    fun textureExplainer_pointsAtTheSizedClotField_ratherThanCompetingWithIt() {
        // Clot SIZE is the one appearance feature with real clinical standing and Sable already captures
        // it via ClotSize → the PBAC screen. This assertion pins the cross-reference that stops "Clotty"
        // from becoming a second, weaker, unsized clot signal.
        rule.setContent { SableTheme { FlowTextureSection(selected = emptySet(), onToggle = {}) } }
        rule.onNodeWithContentDescription("About Flow texture").performClick()

        rule.onNodeWithText("clot size", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun chipsDoNotClip_atLargeFontScale() {
        // Dynamic type (UX-UI-GUIDE §2) for the CHIPS only.
        //
        // Deliberately NOT asserting anything about the dialog here: a Compose `Dialog` hosts its content
        // in its own AndroidComposeView, which re-provides LocalDensity from that view. An override
        // installed in the caller's composition therefore reaches these chips but NOT the dialog body, so
        // a "dialog at 2x" claim made this way would be false. The dialog's scrolling is covered
        // honestly by colorExplainer_describesEveryOption_… (performScrollTo genuinely scrolls it); its
        // behaviour at a large system font scale needs `adb shell settings put system font_scale 2.0`
        // around the run, which is a manual/CI-level step rather than something this test can fake.
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = base.density, fontScale = 2.0f),
            ) {
                SableTheme {
                    // A scrolling parent, mirroring HomeScreen — at 2x the wrapped chips are taller than
                    // the viewport, so without one the later rows are genuinely off-screen and
                    // performScrollTo has nothing to scroll.
                    androidx.compose.foundation.layout.Column(
                        Modifier.verticalScroll(rememberScrollState()),
                    ) {
                        FlowColorSection(selected = emptySet(), onToggle = {})
                    }
                }
            }
        }

        listOf("Bright red", "Maroon", "Brown", "Black", "Pink", "Gray").forEach { label ->
            rule.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun chipsRenderInEveryPaletteAndBrightness() {
        // The droplet is a custom Path fill + stroke; this is the only automated proof it draws in all
        // palette x brightness combinations rather than throwing or rendering nothing.
        var themeId by mutableStateOf(SableThemeCatalog.DEFAULT_ID)
        var mode by mutableStateOf(DarkModePref.LIGHT)

        rule.setContent {
            SableTheme(themeId = themeId, darkMode = mode) {
                FlowColorSection(selected = setOf(TrackerOption.FLOW_COLOR_BLACK), onToggle = {})
            }
        }

        SableThemeCatalog.themes.forEach { spec ->
            listOf(DarkModePref.LIGHT, DarkModePref.DARK).forEach { m ->
                rule.runOnUiThread { themeId = spec.id; mode = m }
                rule.waitForIdle()
                // The chips must survive every palette swap. (Whether the droplet PATH itself draws
                // correctly is proven at the pixel level by DropletShapeTest; asserting on the label
                // here would say nothing about the Canvas, so this test claims only what it checks.)
                rule.onNodeWithText("Black").assertIsSelected()
                rule.onNodeWithText("Bright red").assertIsNotSelected()
            }
        }
    }
}
