package com.hxxp.sable.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Sable's Material 3 color system (UX-UI-GUIDE.md §4). Raw hex is allowed ONLY in this file (the
 * theme definition); UI code references `MaterialTheme.colorScheme.*` roles exclusively.
 *
 * ARCHITECTURE: every theme = a SHARED near-neutral surface ramp (below) + a per-theme [ThemeAccents]
 * set (primary/secondary/tertiary families). This keeps the calm, cohesive Sable canvas across all
 * palettes, bounds the WCAG-contrast risk to the accent pairs, and lets a new theme be a small,
 * verifiable set of accent colours. See ThemeCatalog.kt for the 9 palettes.
 *
 * Contrast (UX §2 / WCAG 1.4.3): the shared surface pairs meet ≥4.5:1 for body text — light
 * onSurface(#1C1B19)/surface(#FBF9F7) ≈ 16:1, onSurfaceVariant(#4A4640)/surfaceVariant(#E7E1DA) ≈ 7:1;
 * dark onSurface(#E6E2DB)/surface(#141311) ≈ 15:1, onSurfaceVariant(#CDC6BD)/surfaceVariant(#4A4640) ≈ 5.5:1.
 * Each accent set uses Material tonal levels (light: primary tone≈40 on white, container tone≈90 on
 * tone≈10; dark: primary tone≈80 on tone≈20, container tone≈30 on tone≈90) → contrast-safe by construction.
 */

// ── Shared near-neutral surface ramp (light) ─────────────────────────────────
private val NeutralBgLight = Color(0xFFFBF9F7)
private val NeutralOnBgLight = Color(0xFF1C1B19)
private val NeutralSurfaceVariantLight = Color(0xFFE7E1DA)
private val NeutralOnSurfaceVariantLight = Color(0xFF4A4640)
private val NeutralOutlineLight = Color(0xFF7B766F)
private val NeutralOutlineVariantLight = Color(0xFFCCC6BE)
private val NeutralInverseSurfaceLight = Color(0xFF31302E)
private val NeutralInverseOnSurfaceLight = Color(0xFFF3F0EB)
private val NeutralSurfaceDimLight = Color(0xFFDCD9D3)
private val NeutralSurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val NeutralSurfaceContainerLowLight = Color(0xFFF5F2EE)
private val NeutralSurfaceContainerLight = Color(0xFFEFEDE8)
private val NeutralSurfaceContainerHighLight = Color(0xFFEAE7E2)
private val NeutralSurfaceContainerHighestLight = Color(0xFFE4E1DC)

// ── Shared near-neutral surface ramp (dark) ──────────────────────────────────
private val NeutralBgDark = Color(0xFF141311)
private val NeutralOnBgDark = Color(0xFFE6E2DB)
private val NeutralSurfaceVariantDark = Color(0xFF4A4640)
private val NeutralOnSurfaceVariantDark = Color(0xFFCDC6BD)
private val NeutralOutlineDark = Color(0xFF969089)
private val NeutralOutlineVariantDark = Color(0xFF4A4640)
private val NeutralInverseSurfaceDark = Color(0xFFE6E2DB)
private val NeutralInverseOnSurfaceDark = Color(0xFF31302E)
private val NeutralSurfaceBrightDark = Color(0xFF3A3835)
private val NeutralSurfaceContainerLowestDark = Color(0xFF0F0E0C)
private val NeutralSurfaceContainerLowDark = Color(0xFF1C1B19)
private val NeutralSurfaceContainerDark = Color(0xFF201F1C)
private val NeutralSurfaceContainerHighDark = Color(0xFF2B2926)
private val NeutralSurfaceContainerHighestDark = Color(0xFF363431)

// ── Shared error roles (standard M3, contrast-safe) ──────────────────────────
private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)
private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

private val ScrimBlack = Color(0xFF000000)

/**
 * The accent (primary/secondary/tertiary) roles of a theme, for ONE brightness. Combined with the
 * shared neutral ramp to form a full [ColorScheme] via [buildColorScheme].
 */
data class ThemeAccents(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
)

/**
 * Fraction each shared-neutral SURFACE role is nudged toward the theme's `primaryContainer` (a
 * perceptual Oklab lerp) so the whole app visibly picks up the selected theme's hue — while contrast
 * stays safe: the tint target is LIGHT in light mode / DARK in dark mode, so surfaces shift hue
 * without flipping lightness, and the on-colours/outline are left neutral. Verified against WCAG.
 */
private const val SURFACE_TINT = 0.16f

/**
 * Build a full [ColorScheme] from a theme's [accents] + the shared neutral ramp for [dark]. Surface
 * FILL roles are tinted toward the theme's `primaryContainer` (see [SURFACE_TINT]); text/`on*`,
 * outline, error and inverse roles stay neutral so contrast is preserved.
 * @param inversePrimary the OTHER brightness's primary (M3 uses it on the inverse surface, e.g. snackbars).
 */
fun buildColorScheme(dark: Boolean, accents: ThemeAccents, inversePrimary: Color): ColorScheme {
    // Tint a neutral surface toward the theme's container hue.
    fun tint(base: Color): Color = lerp(base, accents.primaryContainer, SURFACE_TINT)
    return if (dark) {
        darkColorScheme(
            primary = accents.primary,
            onPrimary = accents.onPrimary,
            primaryContainer = accents.primaryContainer,
            onPrimaryContainer = accents.onPrimaryContainer,
            secondary = accents.secondary,
            onSecondary = accents.onSecondary,
            secondaryContainer = accents.secondaryContainer,
            onSecondaryContainer = accents.onSecondaryContainer,
            tertiary = accents.tertiary,
            onTertiary = accents.onTertiary,
            tertiaryContainer = accents.tertiaryContainer,
            onTertiaryContainer = accents.onTertiaryContainer,
            error = ErrorDark,
            onError = OnErrorDark,
            errorContainer = ErrorContainerDark,
            onErrorContainer = OnErrorContainerDark,
            background = tint(NeutralBgDark),
            onBackground = NeutralOnBgDark,
            surface = tint(NeutralBgDark),
            onSurface = NeutralOnBgDark,
            surfaceVariant = tint(NeutralSurfaceVariantDark),
            onSurfaceVariant = NeutralOnSurfaceVariantDark,
            outline = NeutralOutlineDark,
            outlineVariant = NeutralOutlineVariantDark,
            inverseSurface = NeutralInverseSurfaceDark,
            inverseOnSurface = NeutralInverseOnSurfaceDark,
            inversePrimary = inversePrimary,
            surfaceTint = accents.primary,
            scrim = ScrimBlack,
            surfaceDim = tint(NeutralBgDark),
            surfaceBright = tint(NeutralSurfaceBrightDark),
            surfaceContainerLowest = tint(NeutralSurfaceContainerLowestDark),
            surfaceContainerLow = tint(NeutralSurfaceContainerLowDark),
            surfaceContainer = tint(NeutralSurfaceContainerDark),
            surfaceContainerHigh = tint(NeutralSurfaceContainerHighDark),
            surfaceContainerHighest = tint(NeutralSurfaceContainerHighestDark),
        )
    } else {
        lightColorScheme(
            primary = accents.primary,
            onPrimary = accents.onPrimary,
            primaryContainer = accents.primaryContainer,
            onPrimaryContainer = accents.onPrimaryContainer,
            secondary = accents.secondary,
            onSecondary = accents.onSecondary,
            secondaryContainer = accents.secondaryContainer,
            onSecondaryContainer = accents.onSecondaryContainer,
            tertiary = accents.tertiary,
            onTertiary = accents.onTertiary,
            tertiaryContainer = accents.tertiaryContainer,
            onTertiaryContainer = accents.onTertiaryContainer,
            error = ErrorLight,
            onError = OnErrorLight,
            errorContainer = ErrorContainerLight,
            onErrorContainer = OnErrorContainerLight,
            background = tint(NeutralBgLight),
            onBackground = NeutralOnBgLight,
            surface = tint(NeutralBgLight),
            onSurface = NeutralOnBgLight,
            surfaceVariant = tint(NeutralSurfaceVariantLight),
            onSurfaceVariant = NeutralOnSurfaceVariantLight,
            outline = NeutralOutlineLight,
            outlineVariant = NeutralOutlineVariantLight,
            inverseSurface = NeutralInverseSurfaceLight,
            inverseOnSurface = NeutralInverseOnSurfaceLight,
            inversePrimary = inversePrimary,
            surfaceTint = accents.primary,
            scrim = ScrimBlack,
            surfaceDim = tint(NeutralSurfaceDimLight),
            surfaceBright = tint(NeutralBgLight),
            surfaceContainerLowest = tint(NeutralSurfaceContainerLowestLight),
            surfaceContainerLow = tint(NeutralSurfaceContainerLowLight),
            surfaceContainer = tint(NeutralSurfaceContainerLight),
            surfaceContainerHigh = tint(NeutralSurfaceContainerHighLight),
            surfaceContainerHighest = tint(NeutralSurfaceContainerHighestLight),
        )
    }
}
