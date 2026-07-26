package com.hxxp.sable.ui.tracker

import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.ui.theme.flowSwatchesFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the flow-colour / flow-texture option sets and their copy mapping.
 *
 * Two of these tests are DATA-INTEGRITY tests, not cosmetics: the persisted stable codes (Part F) and
 * the deliberate absence of a retired/never-shipped option are the things a future refactor could break
 * silently, corrupting or mis-decoding rows that users already have.
 */
class FlowAppearanceLabelsTest {

    private val colorOptions = TrackerOption.forCategory(TrackerCategory.FLOW_COLOR)
    private val textureOptions = TrackerOption.forCategory(TrackerCategory.FLOW_TEXTURE)

    @Test
    fun explainerCopyExistsForEveryAppearanceOption() {
        // The info lightbox iterates exactly these two categories, so a missing description would be a
        // runtime crash on opening the dialog. This is the belt to the mapping's braces.
        (colorOptions + textureOptions).forEach { option ->
            val res = flowAppearanceOptionDescriptionRes(option)
            assertTrue("no explainer copy resource for $option", res != 0)
        }
    }

    @Test
    fun explainerCopyLookupRejectsNonAppearanceOptions() {
        // The mapping deliberately uses `else -> error(...)`; prove that is a loud failure rather than a
        // silently wrong string for an option from another category.
        val other = TrackerOption.MOOD_HAPPY
        val thrown = runCatching { flowAppearanceOptionDescriptionRes(other) }.exceptionOrNull()
        assertNotNull("expected an error for a non-appearance option", thrown)
        assertTrue("expected IllegalStateException, got $thrown", thrown is IllegalStateException)
    }

    @Test
    fun everyFlowColorOptionHasASwatch_inBothBrightnesses() {
        // Without this, adding a 7th colour compiles, passes every other JVM test, and then CRASHES on
        // first composition of the Today screen — FlowSwatches.of() ends in `else -> error(...)` because
        // its `when` is over TrackerOption (all ~90 of them), so the compiler cannot enforce coverage the
        // way TrackerLabels' exhaustive `when`s do. This is the JVM guard that makes that a red test
        // rather than a runtime crash; it needs no device because Color and flowSwatchesFor are pure.
        listOf(false, true).forEach { dark ->
            val swatches = flowSwatchesFor(dark)
            colorOptions.forEach { option ->
                runCatching { swatches.of(option) }.onFailure {
                    throw AssertionError("no swatch for $option (dark=$dark): ${it.message}")
                }
            }
            val distinct = colorOptions.map { swatches.of(it) }.toSet()
            assertEquals("two flow-colour options share a swatch (dark=$dark)", colorOptions.size, distinct.size)
        }
    }

    @Test
    fun everyAppearanceOptionHasALabel() {
        (colorOptions + textureOptions).forEach { option ->
            assertTrue("no label resource for $option", trackerOptionLabelRes(option) != 0)
        }
    }

    @Test
    fun bothAppearanceCategoriesHaveTitles() {
        assertTrue(trackerCategoryTitleRes(TrackerCategory.FLOW_COLOR) != 0)
        assertTrue(trackerCategoryTitleRes(TrackerCategory.FLOW_TEXTURE) != 0)
    }

    @Test
    fun persistedCodesAreStable() {
        // PART F: these Int codes are what land in `tracker_logs`. Changing one silently re-points every
        // existing row at a different meaning, so they are pinned here by value, not by ordinal.
        assertEquals(12, TrackerCategory.FLOW_COLOR.code)
        assertEquals(13, TrackerCategory.FLOW_TEXTURE.code)

        assertEquals(1, TrackerOption.FLOW_COLOR_BRIGHT_RED.code)
        assertEquals(2, TrackerOption.FLOW_COLOR_MAROON.code)
        assertEquals(3, TrackerOption.FLOW_COLOR_BROWN.code)
        assertEquals(4, TrackerOption.FLOW_COLOR_BLACK.code)
        assertEquals(5, TrackerOption.FLOW_COLOR_PINK.code)
        assertEquals(6, TrackerOption.FLOW_COLOR_GRAY.code)

        assertEquals(1, TrackerOption.FLOW_TEXTURE_THICK.code)
        assertEquals(2, TrackerOption.FLOW_TEXTURE_WATERY.code)
        assertEquals(3, TrackerOption.FLOW_TEXTURE_CLOTTY.code)
        assertEquals(4, TrackerOption.FLOW_TEXTURE_JELLY.code)
        assertEquals(5, TrackerOption.FLOW_TEXTURE_STRINGY.code)
        assertEquals(6, TrackerOption.FLOW_TEXTURE_TISSUE.code)
    }

    @Test
    fun codesAreUniqueWithinEachAppearanceCategory() {
        listOf(colorOptions, textureOptions).forEach { options ->
            val codes = options.map { it.code }
            assertEquals("duplicate option code within ${options.first().category}", codes.size, codes.toSet().size)
        }
    }

    @Test
    fun storedCodesRoundTripToTheSameOption() {
        // The read path (TrackerRepository) resolves rows via fromCodes; prove every shipped appearance
        // option survives a store→load round trip.
        (colorOptions + textureOptions).forEach { option ->
            assertEquals(option, TrackerOption.fromCodes(option.category.code, option.code))
        }
    }

    @Test
    fun unknownAppearanceCodeDecodesToNull() {
        // Forward-compat: a row written by a NEWER build (e.g. a 7th colour) must decode to null and be
        // dropped, never crash an older build. 99 is deliberately unused in both categories.
        assertEquals(null, TrackerOption.fromCodes(TrackerCategory.FLOW_COLOR.code, 99))
        assertEquals(null, TrackerOption.fromCodes(TrackerCategory.FLOW_TEXTURE.code, 99))
    }

    @Test
    fun shippedOptionSetsAreExactlyWhatWasDecided() {
        // Pins the evidence-driven decision. Notably ORANGE is absent: no source at any tier describes
        // orange menstrual blood, and every consumer source attributes it to an infection, so the swatch
        // could not ship with honest copy attached. If someone adds it, this test should make them argue
        // the evidence first.
        assertEquals(
            listOf(
                TrackerOption.FLOW_COLOR_BRIGHT_RED,
                TrackerOption.FLOW_COLOR_MAROON,
                TrackerOption.FLOW_COLOR_BROWN,
                TrackerOption.FLOW_COLOR_BLACK,
                TrackerOption.FLOW_COLOR_PINK,
                TrackerOption.FLOW_COLOR_GRAY,
            ),
            colorOptions,
        )
        assertEquals(
            listOf(
                TrackerOption.FLOW_TEXTURE_THICK,
                TrackerOption.FLOW_TEXTURE_WATERY,
                TrackerOption.FLOW_TEXTURE_CLOTTY,
                TrackerOption.FLOW_TEXTURE_JELLY,
                TrackerOption.FLOW_TEXTURE_STRINGY,
                TrackerOption.FLOW_TEXTURE_TISSUE,
            ),
            textureOptions,
        )
        assertFalse(
            "no appearance option may be named ORANGE without new evidence",
            TrackerOption.entries.any { it.name.contains("ORANGE") },
        )
    }
}
