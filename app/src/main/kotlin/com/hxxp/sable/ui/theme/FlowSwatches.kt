package com.hxxp.sable.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.hxxp.sable.data.db.entity.TrackerOption

/**
 * REAL-WORLD colour swatches for the optional flow-colour log — deliberately the ONE palette in Sable
 * that does **not** follow the selected theme, and does not change between light and dark.
 *
 * WHY THESE ARE NOT `ColorScheme` ROLES:
 * `MaterialTheme.colorScheme` describes Sable's *brand*, and [buildColorScheme] lerps every surface role
 * toward the active theme's `primaryContainer` (`SURFACE_TINT`); under Material You the roles come from
 * the user's wallpaper and Sable controls nothing. A swatch that depicts something the user **observed**
 * must not shift hue when they pick "Forest" or enable dynamic colour — that would silently misreport the
 * observation. So these are a small, fixed, palette-independent token set instead.
 *
 * WHY ONE SET RATHER THAN A LIGHT/DARK PAIR (this is the important part):
 * An earlier version shipped two tones per colour, lifting the dark-mode tones until each fill cleared
 * ≥3:1 against the dark surfaces on its own. That worked for contrast and **broke the feature**: an
 * accessible "black" came out a light warm grey and "bright red" came out coral, so the droplets no
 * longer showed the colours they were labelled with. Accuracy is the whole point of a colour swatch, so
 * the fill is now the true colour in both modes and perceptibility is carried by the
 * [DROPLET_OUTLINE] ring instead (see [com.hxxp.sable.ui.common.Droplet]).
 *
 * HOW THE MARK STAYS VISIBLE EVERYWHERE — the two mechanisms are complementary, one per regime:
 *  • On DARK surfaces the dark fills (black, maroon, brown, bright red) would sink into the background,
 *    and the white ring is what separates them.
 *  • On LIGHT surfaces the white ring disappears into the background, and the fills — all chosen to clear
 *    ≥3:1 against the light surface ramp — are what separate the mark.
 * So for every surface at least one of {fill, ring} carries the boundary. `FlowSwatchContrastTest`
 * asserts exactly that, across all 9 palettes × light/dark × every backdrop a chip can sit on.
 *
 * And regardless of either: meaning never rests on hue. Every option always shows its **word** label
 * (WCAG 1.4.1), and selection is signalled by a check glyph plus `selected` semantics.
 *
 * These are display tints for a self-reported observation — **not** clinical values (guardrail #8), and
 * they carry no meaning of their own; the meaning is in the label and the explainer copy.
 */
@Immutable
data class FlowSwatches(
    val brightRed: Color,
    val maroon: Color,
    val brown: Color,
    val black: Color,
    val pink: Color,
    val gray: Color,
) {
    /**
     * The tint for a flow-colour option. Exhaustive over the six [com.hxxp.sable.data.db.entity
     * .TrackerCategory.FLOW_COLOR] options; anything else is a programming error, not user data —
     * `FlowAppearanceLabelsTest` proves the mapping is total for that category.
     */
    fun of(option: TrackerOption): Color = when (option) {
        TrackerOption.FLOW_COLOR_BRIGHT_RED -> brightRed
        TrackerOption.FLOW_COLOR_MAROON -> maroon
        TrackerOption.FLOW_COLOR_BROWN -> brown
        TrackerOption.FLOW_COLOR_BLACK -> black
        TrackerOption.FLOW_COLOR_PINK -> pink
        TrackerOption.FLOW_COLOR_GRAY -> gray
        else -> error("no flow-colour swatch for $option — only FLOW_COLOR options have one")
    }
}

/**
 * The shipped swatches: what each colour actually looks like, used unchanged in light and dark.
 *
 * "Black" is a very dark warm brown-black rather than pure `#000000`, because very dark menstrual blood
 * is not pure black. "Gray" is a mid warm grey — the "gray to grayish-white" of the option's copy — kept
 * dark enough to hold its own edge on the light surface ramp. Every value clears ≥3:1 against the light
 * surfaces so the light-mode regime described above holds; the white ring covers the dark-mode regime.
 */
val SableFlowSwatches: FlowSwatches = FlowSwatches(
    brightRed = Color(0xFFC62828),
    maroon = Color(0xFF7B1D28),
    brown = Color(0xFF6B4226),
    black = Color(0xFF2A1E1C),
    // Pink and gray are the two light colours, so they are the two the light-surface floor actually
    // binds: truer pastels measured 2.92–2.97:1 against surfaceContainerHighest. These are the deepest
    // shades that still plainly read as "pink" and "gray" while holding their own edge — the white ring
    // cannot rescue them here, because on a light surface it is the RING that disappears.
    pink = Color(0xFFC25572),
    gray = Color(0xFF7C7770),
)

/**
 * The ring drawn around every droplet. Pure white and theme-independent on purpose: it is the mechanism
 * that keeps a near-black droplet visible on a near-black surface, in every palette the user can pick and
 * under Material You, where Sable does not control the surface colour at all. On light surfaces it simply
 * recedes and the fill takes over.
 */
val DROPLET_OUTLINE: Color = Color.White

/**
 * The swatches, read by UI code so no screen file holds a colour literal (the `Color.kt` rule). Constant
 * today; kept as a CompositionLocal so a preview or test can substitute a set without touching call sites.
 */
val LocalFlowSwatches = staticCompositionLocalOf { SableFlowSwatches }
