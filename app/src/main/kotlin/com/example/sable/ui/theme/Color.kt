package com.example.sable.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Sable's warm-neutral Material 3 color schemes (CLAUDE.md §B.0.1, UX-UI-GUIDE.md §4).
 *
 * Deliberately soft charcoal / warm greige grounds with ONE warm accent (muted amber/terracotta) —
 * NOT baby-pink, NOT floral. Raw hex is allowed ONLY here (the theme definition); UI code references
 * `MaterialTheme.colorScheme.*` roles exclusively, which makes theme-swapping (later phase) trivial
 * and keeps contrast safe.
 *
 * Contrast (UX §2, WCAG 1.4.3): the key text pairs were computed to meet ≥4.5:1 for body text —
 * light `onSurface`(#1E1B18)/`surface`(#FCF8F3) ≈ 15:1, `onPrimary`(white)/`primary`(#8A5215) ≈ 6.4:1,
 * `onSurfaceVariant`(#4C453C)/`surfaceVariant`(#ECE1D3) ≈ 7.3:1; dark `onSurface`(#EBE1D6)/`surface`
 * (#16130F) ≈ 15:1, `onPrimary`(#4A2800)/`primary`(#FFB870) ≈ 7.7:1. Container `on*` pairs are
 * dark-on-light (light theme) / light-on-dark (dark theme) by construction.
 */

// ── Light ───────────────────────────────────────────────────────────────────
private val WarmPrimaryLight = Color(0xFF8A5215)
private val WarmOnPrimaryLight = Color(0xFFFFFFFF)
private val WarmPrimaryContainerLight = Color(0xFFFFDCBC)
private val WarmOnPrimaryContainerLight = Color(0xFF2E1500)
private val WarmSecondaryLight = Color(0xFF745B43)
private val WarmOnSecondaryLight = Color(0xFFFFFFFF)
private val WarmSecondaryContainerLight = Color(0xFFFDDDC0)
private val WarmOnSecondaryContainerLight = Color(0xFF2A1706)
private val WarmTertiaryLight = Color(0xFF5F6135)
private val WarmOnTertiaryLight = Color(0xFFFFFFFF)
private val WarmTertiaryContainerLight = Color(0xFFE4E5A6)
private val WarmOnTertiaryContainerLight = Color(0xFF1C1D00)
private val WarmErrorLight = Color(0xFFBA1A1A)
private val WarmOnErrorLight = Color(0xFFFFFFFF)
private val WarmErrorContainerLight = Color(0xFFFFDAD6)
private val WarmOnErrorContainerLight = Color(0xFF410002)
private val WarmBackgroundLight = Color(0xFFFCF8F3)
private val WarmOnBackgroundLight = Color(0xFF1E1B18)
private val WarmSurfaceLight = Color(0xFFFCF8F3)
private val WarmOnSurfaceLight = Color(0xFF1E1B18)
private val WarmSurfaceVariantLight = Color(0xFFECE1D3)
private val WarmOnSurfaceVariantLight = Color(0xFF4C453C)
private val WarmOutlineLight = Color(0xFF847568)
private val WarmOutlineVariantLight = Color(0xFFD6C6B6)
private val WarmInverseSurfaceLight = Color(0xFF33302B)
private val WarmInverseOnSurfaceLight = Color(0xFFF7F0E7)
private val WarmInversePrimaryLight = Color(0xFFFFB870)
private val WarmSurfaceDimLight = Color(0xFFE0D9CF)
private val WarmSurfaceBrightLight = Color(0xFFFCF8F3)
private val WarmSurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val WarmSurfaceContainerLowLight = Color(0xFFF7F1E9)
private val WarmSurfaceContainerLight = Color(0xFFF1EBE2)
private val WarmSurfaceContainerHighLight = Color(0xFFEBE5DB)
private val WarmSurfaceContainerHighestLight = Color(0xFFE5DFD5)

val SableLightColorScheme = lightColorScheme(
    primary = WarmPrimaryLight,
    onPrimary = WarmOnPrimaryLight,
    primaryContainer = WarmPrimaryContainerLight,
    onPrimaryContainer = WarmOnPrimaryContainerLight,
    secondary = WarmSecondaryLight,
    onSecondary = WarmOnSecondaryLight,
    secondaryContainer = WarmSecondaryContainerLight,
    onSecondaryContainer = WarmOnSecondaryContainerLight,
    tertiary = WarmTertiaryLight,
    onTertiary = WarmOnTertiaryLight,
    tertiaryContainer = WarmTertiaryContainerLight,
    onTertiaryContainer = WarmOnTertiaryContainerLight,
    error = WarmErrorLight,
    onError = WarmOnErrorLight,
    errorContainer = WarmErrorContainerLight,
    onErrorContainer = WarmOnErrorContainerLight,
    background = WarmBackgroundLight,
    onBackground = WarmOnBackgroundLight,
    surface = WarmSurfaceLight,
    onSurface = WarmOnSurfaceLight,
    surfaceVariant = WarmSurfaceVariantLight,
    onSurfaceVariant = WarmOnSurfaceVariantLight,
    outline = WarmOutlineLight,
    outlineVariant = WarmOutlineVariantLight,
    inverseSurface = WarmInverseSurfaceLight,
    inverseOnSurface = WarmInverseOnSurfaceLight,
    inversePrimary = WarmInversePrimaryLight,
    surfaceTint = WarmPrimaryLight,
    surfaceDim = WarmSurfaceDimLight,
    surfaceBright = WarmSurfaceBrightLight,
    surfaceContainerLowest = WarmSurfaceContainerLowestLight,
    surfaceContainerLow = WarmSurfaceContainerLowLight,
    surfaceContainer = WarmSurfaceContainerLight,
    surfaceContainerHigh = WarmSurfaceContainerHighLight,
    surfaceContainerHighest = WarmSurfaceContainerHighestLight,
)

// ── Dark ────────────────────────────────────────────────────────────────────
private val WarmPrimaryDark = Color(0xFFFFB870)
private val WarmOnPrimaryDark = Color(0xFF4A2800)
private val WarmPrimaryContainerDark = Color(0xFF6A3F12)
private val WarmOnPrimaryContainerDark = Color(0xFFFFDCBC)
private val WarmSecondaryDark = Color(0xFFE1C1A4)
private val WarmOnSecondaryDark = Color(0xFF402C18)
private val WarmSecondaryContainerDark = Color(0xFF5A4331)
private val WarmOnSecondaryContainerDark = Color(0xFFFDDDC0)
private val WarmTertiaryDark = Color(0xFFC8CA8C)
private val WarmOnTertiaryDark = Color(0xFF31330C)
private val WarmTertiaryContainerDark = Color(0xFF484A20)
private val WarmOnTertiaryContainerDark = Color(0xFFE4E5A6)
private val WarmErrorDark = Color(0xFFFFB4AB)
private val WarmOnErrorDark = Color(0xFF690005)
private val WarmErrorContainerDark = Color(0xFF93000A)
private val WarmOnErrorContainerDark = Color(0xFFFFDAD6)
private val WarmBackgroundDark = Color(0xFF16130F)
private val WarmOnBackgroundDark = Color(0xFFEBE1D6)
private val WarmSurfaceDark = Color(0xFF16130F)
private val WarmOnSurfaceDark = Color(0xFFEBE1D6)
private val WarmSurfaceVariantDark = Color(0xFF4C453C)
private val WarmOnSurfaceVariantDark = Color(0xFFD0C4B4)
private val WarmOutlineDark = Color(0xFF9C8E7F)
private val WarmOutlineVariantDark = Color(0xFF4C453C)
private val WarmInverseSurfaceDark = Color(0xFFEBE1D6)
private val WarmInverseOnSurfaceDark = Color(0xFF33302B)
private val WarmInversePrimaryDark = Color(0xFF8A5215)
private val WarmSurfaceDimDark = Color(0xFF16130F)
private val WarmSurfaceBrightDark = Color(0xFF3D3833)
private val WarmSurfaceContainerLowestDark = Color(0xFF100D0A)
private val WarmSurfaceContainerLowDark = Color(0xFF1E1B18)
private val WarmSurfaceContainerDark = Color(0xFF221E1A)
private val WarmSurfaceContainerHighDark = Color(0xFF2D2925)
private val WarmSurfaceContainerHighestDark = Color(0xFF38332F)

val SableDarkColorScheme = darkColorScheme(
    primary = WarmPrimaryDark,
    onPrimary = WarmOnPrimaryDark,
    primaryContainer = WarmPrimaryContainerDark,
    onPrimaryContainer = WarmOnPrimaryContainerDark,
    secondary = WarmSecondaryDark,
    onSecondary = WarmOnSecondaryDark,
    secondaryContainer = WarmSecondaryContainerDark,
    onSecondaryContainer = WarmOnSecondaryContainerDark,
    tertiary = WarmTertiaryDark,
    onTertiary = WarmOnTertiaryDark,
    tertiaryContainer = WarmTertiaryContainerDark,
    onTertiaryContainer = WarmOnTertiaryContainerDark,
    error = WarmErrorDark,
    onError = WarmOnErrorDark,
    errorContainer = WarmErrorContainerDark,
    onErrorContainer = WarmOnErrorContainerDark,
    background = WarmBackgroundDark,
    onBackground = WarmOnBackgroundDark,
    surface = WarmSurfaceDark,
    onSurface = WarmOnSurfaceDark,
    surfaceVariant = WarmSurfaceVariantDark,
    onSurfaceVariant = WarmOnSurfaceVariantDark,
    outline = WarmOutlineDark,
    outlineVariant = WarmOutlineVariantDark,
    inverseSurface = WarmInverseSurfaceDark,
    inverseOnSurface = WarmInverseOnSurfaceDark,
    inversePrimary = WarmInversePrimaryDark,
    surfaceTint = WarmPrimaryDark,
    surfaceDim = WarmSurfaceDimDark,
    surfaceBright = WarmSurfaceBrightDark,
    surfaceContainerLowest = WarmSurfaceContainerLowestDark,
    surfaceContainerLow = WarmSurfaceContainerLowDark,
    surfaceContainer = WarmSurfaceContainerDark,
    surfaceContainerHigh = WarmSurfaceContainerHighDark,
    surfaceContainerHighest = WarmSurfaceContainerHighestDark,
)
