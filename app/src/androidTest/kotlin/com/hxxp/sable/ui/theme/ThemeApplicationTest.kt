package com.hxxp.sable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.DarkModePref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the theme colours actually APPLY (Task 1): that [SableTheme] resolves the selected palette +
 * light/dark and hands it to `MaterialTheme.colorScheme`, and that each theme is visibly distinct
 * (the per-theme surface tint differentiates their surfaces, not just their accents).
 *
 * Uses `createComposeRule` (a plain test host — no FLAG_SECURE), so we can read the applied scheme.
 */
@RunWith(AndroidJUnit4::class)
class ThemeApplicationTest {

    @get:Rule
    val rule = createComposeRule()

    private fun applied(themeId: String?, darkMode: DarkModePref): ColorScheme {
        lateinit var captured: ColorScheme
        rule.setContent {
            SableTheme(themeId = themeId, darkMode = darkMode) {
                captured = MaterialTheme.colorScheme
            }
        }
        rule.waitForIdle()
        return captured
    }

    @Test
    fun sableTheme_light_appliesTheSelectedPaletteScheme() {
        val scheme = applied("ocean", DarkModePref.LIGHT)
        val expected = SableThemeCatalog.byId("ocean").lightScheme
        assertEquals(expected.primary, scheme.primary)
        assertEquals(expected.primaryContainer, scheme.primaryContainer)
        assertEquals(expected.surface, scheme.surface) // includes the theme surface tint
    }

    @Test
    fun sableTheme_darkOverride_appliesDarkScheme() {
        val scheme = applied("rose", DarkModePref.DARK)
        val expected = SableThemeCatalog.byId("rose").darkScheme
        assertEquals(expected.primary, scheme.primary)
        assertEquals(expected.surface, scheme.surface)
    }

    @Test
    fun sableTheme_unknownId_fallsBackToDefault() {
        val scheme = applied("does_not_exist", DarkModePref.LIGHT)
        assertEquals(SableThemeCatalog.default.lightScheme.primary, scheme.primary)
    }

    @Test
    fun themes_areVisiblyDistinct_surfacesDifferByTint() {
        val sable = SableThemeCatalog.byId("warm_neutral").lightScheme
        val ocean = SableThemeCatalog.byId("ocean").lightScheme
        val rose = SableThemeCatalog.byId("rose").lightScheme
        // Surfaces (not just accents) differ between themes → the theme visibly applies app-wide.
        assertNotEquals(sable.surface, ocean.surface)
        assertNotEquals(sable.surface, rose.surface)
        assertNotEquals(ocean.surface, rose.surface)
        assertNotEquals(sable.primary, ocean.primary)
    }

    @Test
    fun lightAndDark_differ() {
        val light = SableThemeCatalog.byId("forest").lightScheme
        val dark = SableThemeCatalog.byId("forest").darkScheme
        assertNotEquals(light.surface, dark.surface)
        assertNotEquals(light.primary, dark.primary)
    }
}
