package com.hxxp.sable.ui.tracker

import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the ONE part of the tracker UI that the compiler can't check for us: the [TrackerGroup] lists
 * are hand-written, so a category could be forgotten (it would then never render) or listed twice.
 * (The label `when`s in TrackerLabels.kt are exhaustive with no `else`, so those can't miss an entry —
 * a new option without a label is a compile error, not a runtime blank.)
 */
class TrackerGroupingTest {

    @Test
    fun everyCategoryAppearsInExactlyOneGroup() {
        val grouped: List<TrackerCategory> = TrackerGroup.entries.flatMap { it.categories }

        // No category is listed more than once across all groups.
        assertEquals(
            "a category is duplicated across tracker groups",
            grouped.size,
            grouped.toSet().size,
        )
        // The tracker groups and the "rendered by a dedicated surface" set must PARTITION every category:
        // together they cover everything (nothing silently missing from the UI) and they never overlap
        // (nothing rendered twice on the same screen).
        assertTrue(
            "a category is both in a tracker group and marked as rendered elsewhere: " +
                grouped.intersect(TrackerGroup.CATEGORIES_RENDERED_ELSEWHERE),
            grouped.none { it in TrackerGroup.CATEGORIES_RENDERED_ELSEWHERE },
        )
        assertEquals(
            "tracker groups + CATEGORIES_RENDERED_ELSEWHERE must cover every TrackerCategory exactly once",
            TrackerCategory.entries.toSet(),
            grouped.toSet() + TrackerGroup.CATEGORIES_RENDERED_ELSEWHERE,
        )
    }

    @Test
    fun flowAppearanceCategoriesAreNotAmongTheTrackers() {
        // Pins the intent of CATEGORIES_RENDERED_ELSEWHERE: these two are rendered under "Today's flow"
        // by their own sections, so seeing them among the trackers would be a duplicate-UI regression.
        val grouped = TrackerGroup.entries.flatMap { it.categories }
        assertTrue("FLOW_COLOR must not render among the trackers", TrackerCategory.FLOW_COLOR !in grouped)
        assertTrue("FLOW_TEXTURE must not render among the trackers", TrackerCategory.FLOW_TEXTURE !in grouped)
    }

    @Test
    fun flowColorIsSingleSelectAndFlowTextureIsMulti() {
        // Semantics, not cosmetics: a clinician asks for ONE predominant colour, whereas textures
        // genuinely co-occur (clotty AND stringy), so forcing one would record something untrue.
        assertTrue("flow colour must be single-select", TrackerCategory.FLOW_COLOR.singleSelect)
        assertTrue("flow texture must be multi-select", !TrackerCategory.FLOW_TEXTURE.singleSelect)
    }

    @Test
    fun everyCategoryHasAtLeastOneOption() {
        // A category with no options would render an empty section header.
        TrackerCategory.entries.forEach { category ->
            assertTrue(
                "category $category must have at least one option",
                TrackerOption.forCategory(category).isNotEmpty(),
            )
        }
    }

    @Test
    fun optionLabelLookupIsTotalForEveryOption() {
        // Calling the exhaustive mapping for every option must never throw (belt-and-braces over the
        // compile-time exhaustiveness); also proves forCategory + the label map agree on membership.
        TrackerOption.entries.forEach { option ->
            trackerOptionLabelRes(option)
            trackerCategoryTitleRes(option.category)
        }
    }
}
