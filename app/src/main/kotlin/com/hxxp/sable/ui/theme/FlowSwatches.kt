package com.hxxp.sable.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.hxxp.sable.data.db.entity.TrackerOption

/**
 * REAL-WORLD colour swatches for the optional flow-colour log — deliberately the ONE palette in Sable
 * that does **not** follow the selected theme.
 *
 * WHY THESE ARE NOT `ColorScheme` ROLES (the whole point of this file):
 * `MaterialTheme.colorScheme` describes Sable's *brand*, and [buildColorScheme] lerps every surface role
 * toward the active theme's `primaryContainer` (`SURFACE_TINT`); under Material You the roles come from
 * the user's wallpaper and Sable controls nothing. A swatch that depicts something the user **observed**
 * must not shift hue when they pick "Forest" or enable dynamic colour — that would silently misreport the
 * observation. So these are a small, fixed, palette-independent token set instead.
 *
 * WHY RAW HEX IS ALLOWED HERE:
 * `UX-UI-GUIDE.md` §4 bans literals in *UI code* and explicitly permits "a small set of custom semantic
 * tokens … added via the theme, not inline"; `Color.kt` restates it as "raw hex is allowed ONLY in [the]
 * theme definition". This file is that theme layer — UI code reads [LocalFlowSwatches] and contains zero
 * literals, exactly as it reads `MaterialTheme.colorScheme.primary`.
 *
 * WHY LIGHT AND DARK TONES:
 * a near-black droplet is invisible on the dark surface ramp (`#141311`), and a pale pink is invisible on
 * the light one. Each swatch therefore ships two tones of the same hue family (light ≈ M3 tone 40, dark ≈
 * tone 75–80) and [SableTheme] provides the set already resolved for the app's **resolved** brightness —
 * not `isSystemInDarkTheme()`, which would be wrong under a user LIGHT/DARK override.
 *
 * LEGIBILITY IS STRUCTURAL, NOT CHROMATIC: every option always shows its **word** label (colour is never
 * a lone cue — WCAG 1.4.1), and every droplet is stroked with `colorScheme.outline` so its silhouette
 * clears the ≥3:1 non-text floor in every palette regardless of how close the fill sits to the surface.
 * `FlowSwatchContrastTest` gates the fills across all 9 palettes × light/dark.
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
     * `FlowSwatchContrastTest` proves the mapping is total for that category.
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
 * Tones for the LIGHT surface ramp (≈ M3 tone 40): dark enough to read as the named colour against
 * `#FBF9F7`-family surfaces while staying distinguishable from its neighbours.
 *
 * "Black" is intentionally a very dark warm brown-black rather than pure `#000000`: real very-dark
 * menstrual blood is not pure black, and a true black would collapse against the dark ramp.
 */
private val FlowSwatchesLight = FlowSwatches(
    brightRed = Color(0xFFC0281E),
    maroon = Color(0xFF7B1E2B),
    brown = Color(0xFF6E4630),
    black = Color(0xFF2E2422),
    // Deeper than a "natural" pink on purpose: the lighter shade this started as measured 2.99:1 against
    // surfaceContainerHighest on the neutral palettes — a fraction under the floor. FlowSwatchContrastTest
    // is what caught it.
    pink = Color(0xFFB4506C),
    gray = Color(0xFF67615E),
)

/**
 * Tones for the DARK surface ramp (≈ M3 tone 80–85): lifted so each droplet stays visible on
 * `#141311`-family surfaces, while keeping the hue relationships (red vs maroon vs brown) readable.
 *
 * These are LIGHTER than a first instinct would pick, and deliberately so: the binding constraint is not
 * the page background but `secondaryContainer` — the fill M3 gives a SELECTED FilterChip — which is the
 * lightest surface a droplet ever sits on in dark mode. Tones that looked right against the page measured
 * 2.75–3.00:1 there. FlowSwatchContrastTest is what caught it.
 *
 * The unavoidable consequence: on a dark canvas an accessible "black" is a light warm grey-brown and an
 * accessible "bright red" is a coral. That is exactly why the word label is mandatory and the droplet is
 * only ever reinforcement — a dark colour cannot be both faithfully dark and legible on a dark surface.
 */
private val FlowSwatchesDark = FlowSwatches(
    brightRed = Color(0xFFFF8577),
    maroon = Color(0xFFE58F98),
    brown = Color(0xFFCFA184),
    black = Color(0xFFB39C8F),
    pink = Color(0xFFF7AABA),
    gray = Color(0xFFBFBFBF),
)

/** The swatch set for a resolved brightness. Used by [SableTheme]; also handy for tests/previews. */
fun flowSwatchesFor(dark: Boolean): FlowSwatches = if (dark) FlowSwatchesDark else FlowSwatchesLight

/**
 * The swatch set already resolved for the app's current brightness, provided by [SableTheme].
 *
 * Defaults to the LIGHT set so a preview or test that forgets to wrap in [SableTheme] still renders real
 * droplets rather than blanks.
 */
val LocalFlowSwatches = staticCompositionLocalOf { FlowSwatchesLight }
