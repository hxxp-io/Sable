package com.hxxp.sable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.hxxp.sable.R

/**
 * The nine selectable Sable palettes (Task 2): 3 NEUTRAL, 3 SOFT (the "girly" pinks/purples/pastels —
 * labelled with the warm, respectful brand voice, §B.0.1), 3 EXPRESSIVE (distinctive, aesthetically
 * pleasing). Every palette is a per-theme [ThemeAccents] pair (light + dark) on the shared neutral
 * ramp (Color.kt). The DEFAULT is the warm-neutral "Sable" — a genuinely neutral default per the brand
 * rule (pink is offered, NEVER forced).
 */
enum class ThemeCategory(val displayNameRes: Int) {
    NEUTRAL(R.string.theme_category_neutral),
    SOFT(R.string.theme_category_soft),
    EXPRESSIVE(R.string.theme_category_expressive),
}

/** One selectable theme: a stable [id], a display name, a category, and its light/dark schemes. */
class SableThemeSpec(
    val id: String,
    val displayNameRes: Int,
    val category: ThemeCategory,
    private val lightAccents: ThemeAccents,
    private val darkAccents: ThemeAccents,
) {
    val lightScheme: ColorScheme by lazy { buildColorScheme(false, lightAccents, inversePrimary = darkAccents.primary) }
    val darkScheme: ColorScheme by lazy { buildColorScheme(true, darkAccents, inversePrimary = lightAccents.primary) }
}

object SableThemeCatalog {

    /** Id of the default (warm-neutral "Sable") theme — used when the stored id is null/unknown. */
    const val DEFAULT_ID: String = "warm_neutral"

    // ── NEUTRAL ──────────────────────────────────────────────────────────────
    private val warmNeutral = SableThemeSpec(
        id = "warm_neutral", displayNameRes = R.string.theme_warm_neutral, category = ThemeCategory.NEUTRAL,
        lightAccents = ThemeAccents(
            Color(0xFF8A5215), Color(0xFFFFFFFF), Color(0xFFFFDCBC), Color(0xFF2E1500),
            Color(0xFF755A42), Color(0xFFFFFFFF), Color(0xFFFFDCBC), Color(0xFF2A1706),
            Color(0xFF5C6135), Color(0xFFFFFFFF), Color(0xFFE1E6AE), Color(0xFF191E00),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFFFB877), Color(0xFF4B2800), Color(0xFF6A3D00), Color(0xFFFFDCBC),
            Color(0xFFE5C1A3), Color(0xFF422C17), Color(0xFF5B422B), Color(0xFFFFDCBC),
            Color(0xFFC5CA94), Color(0xFF2E3300), Color(0xFF444A1F), Color(0xFFE1E6AE),
        ),
    )
    private val coolSlate = SableThemeSpec(
        id = "cool_slate", displayNameRes = R.string.theme_cool_slate, category = ThemeCategory.NEUTRAL,
        lightAccents = ThemeAccents(
            Color(0xFF3D6373), Color(0xFFFFFFFF), Color(0xFFC0E9FB), Color(0xFF001F29),
            Color(0xFF4C616B), Color(0xFFFFFFFF), Color(0xFFCFE6F1), Color(0xFF071E27),
            Color(0xFF595C7E), Color(0xFFFFFFFF), Color(0xFFE0E0FF), Color(0xFF161937),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFA5CDDF), Color(0xFF063543), Color(0xFF234C5B), Color(0xFFC0E9FB),
            Color(0xFFB3CAD5), Color(0xFF1E333C), Color(0xFF354A53), Color(0xFFCFE6F1),
            Color(0xFFC2C3EB), Color(0xFF2B2E4D), Color(0xFF414465), Color(0xFFE0E0FF),
        ),
    )
    private val greigeStone = SableThemeSpec(
        id = "greige_mono", displayNameRes = R.string.theme_greige_mono, category = ThemeCategory.NEUTRAL,
        lightAccents = ThemeAccents(
            Color(0xFF5E5C55), Color(0xFFFFFFFF), Color(0xFFE5E1D6), Color(0xFF1B1A15),
            Color(0xFF625F57), Color(0xFFFFFFFF), Color(0xFFE9E2D5), Color(0xFF1E1B13),
            Color(0xFF5B6060), Color(0xFFFFFFFF), Color(0xFFDDE4E3), Color(0xFF171D1D),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFC8C5BB), Color(0xFF302F29), Color(0xFF46453F), Color(0xFFE5E1D6),
            Color(0xFFCCC6B8), Color(0xFF333027), Color(0xFF4A473C), Color(0xFFE9E2D5),
            Color(0xFFC4C8C7), Color(0xFF2D3231), Color(0xFF434948), Color(0xFFDDE4E3),
        ),
    )

    // ── SOFT ("girly" — pink / lavender / blush) ─────────────────────────────
    private val rose = SableThemeSpec(
        id = "rose", displayNameRes = R.string.theme_rose, category = ThemeCategory.SOFT,
        lightAccents = ThemeAccents(
            Color(0xFF9C4145), Color(0xFFFFFFFF), Color(0xFFFFDAD8), Color(0xFF40000A),
            Color(0xFF775655), Color(0xFFFFFFFF), Color(0xFFFFDAD8), Color(0xFF2C1516),
            Color(0xFF755A2F), Color(0xFFFFFFFF), Color(0xFFFFDEA8), Color(0xFF281900),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFFFB3B1), Color(0xFF5F1319), Color(0xFF7E2A2E), Color(0xFFFFDAD8),
            Color(0xFFE6BDBB), Color(0xFF44292A), Color(0xFF5D3F3F), Color(0xFFFFDAD8),
            Color(0xFFE6C08C), Color(0xFF402D04), Color(0xFF5A4219), Color(0xFFFFDEA8),
        ),
    )
    private val lilac = SableThemeSpec(
        id = "lilac", displayNameRes = R.string.theme_lilac, category = ThemeCategory.SOFT,
        lightAccents = ThemeAccents(
            Color(0xFF6750A4), Color(0xFFFFFFFF), Color(0xFFEADDFF), Color(0xFF22005D),
            Color(0xFF625B71), Color(0xFFFFFFFF), Color(0xFFE8DEF8), Color(0xFF1E192B),
            Color(0xFF7E5260), Color(0xFFFFFFFF), Color(0xFFFFD8E4), Color(0xFF31111D),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFD0BCFF), Color(0xFF381E72), Color(0xFF4F378A), Color(0xFFEADDFF),
            Color(0xFFCCC2DC), Color(0xFF332D41), Color(0xFF4A4458), Color(0xFFE8DEF8),
            Color(0xFFEFB8C8), Color(0xFF4A2532), Color(0xFF633B48), Color(0xFFFFD8E4),
        ),
    )
    private val blush = SableThemeSpec(
        id = "blush", displayNameRes = R.string.theme_blush, category = ThemeCategory.SOFT,
        lightAccents = ThemeAccents(
            Color(0xFFB4356C), Color(0xFFFFFFFF), Color(0xFFFFD9E3), Color(0xFF3E0021),
            Color(0xFF74565F), Color(0xFFFFFFFF), Color(0xFFFFD9E3), Color(0xFF2B151C),
            Color(0xFF7E5539), Color(0xFFFFFFFF), Color(0xFFFFDBC9), Color(0xFF301400),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFFFB0CC), Color(0xFF650034), Color(0xFF8C1B53), Color(0xFFFFD9E3),
            Color(0xFFE2BDC6), Color(0xFF422931), Color(0xFF5A3F47), Color(0xFFFFD9E3),
            Color(0xFFF1BB94), Color(0xFF4A2800), Color(0xFF653E21), Color(0xFFFFDBC9),
        ),
    )

    // ── EXPRESSIVE (distinctive, aesthetically pleasing) ─────────────────────
    private val forest = SableThemeSpec(
        id = "forest", displayNameRes = R.string.theme_forest, category = ThemeCategory.EXPRESSIVE,
        lightAccents = ThemeAccents(
            Color(0xFF386A3F), Color(0xFFFFFFFF), Color(0xFFB8F1BC), Color(0xFF00210B),
            Color(0xFF52634F), Color(0xFFFFFFFF), Color(0xFFD5E8CF), Color(0xFF101F10),
            Color(0xFF38656B), Color(0xFFFFFFFF), Color(0xFFBCEBF1), Color(0xFF001F23),
        ),
        darkAccents = ThemeAccents(
            Color(0xFF9DD4A1), Color(0xFF013912), Color(0xFF1E5228), Color(0xFFB8F1BC),
            Color(0xFFB9CCB3), Color(0xFF253423), Color(0xFF3B4B38), Color(0xFFD5E8CF),
            Color(0xFFA0CFD5), Color(0xFF00363C), Color(0xFF1E4D53), Color(0xFFBCEBF1),
        ),
    )
    private val ocean = SableThemeSpec(
        id = "ocean", displayNameRes = R.string.theme_ocean, category = ThemeCategory.EXPRESSIVE,
        lightAccents = ThemeAccents(
            Color(0xFF35618E), Color(0xFFFFFFFF), Color(0xFFD1E4FF), Color(0xFF001C38),
            Color(0xFF535F70), Color(0xFFFFFFFF), Color(0xFFD7E3F8), Color(0xFF101C2B),
            Color(0xFF6C5677), Color(0xFFFFFFFF), Color(0xFFF4D9FF), Color(0xFF251431),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFA0CAFD), Color(0xFF003060), Color(0xFF184776), Color(0xFFD1E4FF),
            Color(0xFFBBC7DB), Color(0xFF253141), Color(0xFF3B4858), Color(0xFFD7E3F8),
            Color(0xFFD8BDE4), Color(0xFF3B2947), Color(0xFF533F5F), Color(0xFFF4D9FF),
        ),
    )
    private val plum = SableThemeSpec(
        id = "plum", displayNameRes = R.string.theme_plum, category = ThemeCategory.EXPRESSIVE,
        lightAccents = ThemeAccents(
            Color(0xFF8E4257), Color(0xFFFFFFFF), Color(0xFFFFD9DF), Color(0xFF3B0716),
            Color(0xFF75565B), Color(0xFFFFFFFF), Color(0xFFFFD9DF), Color(0xFF2C151A),
            Color(0xFF7A5732), Color(0xFFFFFFFF), Color(0xFFFFDCBB), Color(0xFF2C1700),
        ),
        darkAccents = ThemeAccents(
            Color(0xFFFFB2BE), Color(0xFF56111F), Color(0xFF722A38), Color(0xFFFFD9DF),
            Color(0xFFE5BDC1), Color(0xFF43292D), Color(0xFF5C3F43), Color(0xFFFFD9DF),
            Color(0xFFEDBE90), Color(0xFF452A08), Color(0xFF5E401D), Color(0xFFFFDCBB),
        ),
    )

    /** All nine, in display order (grouped by category). */
    val themes: List<SableThemeSpec> = listOf(
        warmNeutral, coolSlate, greigeStone, // neutral
        rose, lilac, blush, // soft
        forest, ocean, plum, // expressive
    )

    val default: SableThemeSpec = warmNeutral

    /** Resolve a stored id to a spec; unknown/null falls back to the default (graceful, append-only ids). */
    fun byId(id: String?): SableThemeSpec = themes.firstOrNull { it.id == id } ?: default
}
