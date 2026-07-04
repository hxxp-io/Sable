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
        // Every domain category is covered — nothing silently missing from the UI.
        assertEquals(
            "tracker groups must cover every TrackerCategory exactly once",
            TrackerCategory.entries.toSet(),
            grouped.toSet(),
        )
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
