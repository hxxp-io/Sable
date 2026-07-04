package com.hxxp.sable.ui.weight

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.WeightUnit
import com.hxxp.sable.domain.weight.TrendDirection
import com.hxxp.sable.domain.weight.WeightTrend
import java.util.Locale

/**
 * UI-edge formatting + input bounds for weight (Task 5). Storage is canonical grams; everything the
 * user sees or types is in their chosen [WeightUnit]. Numbers format to one decimal in the device
 * locale (so a comma-decimal locale shows "70,4"); parsing accepts either separator.
 */
object WeightFormat {

    /** Sane human bounds for input validation, in canonical grams (≈20 kg … ≈400 kg). */
    const val MIN_GRAMS: Int = 20_000
    const val MAX_GRAMS: Int = 400_000

    /** The value only, one decimal, no unit — e.g. "70.4". */
    fun value(grams: Int, unit: WeightUnit): String =
        String.format(Locale.getDefault(), "%.1f", unit.fromGrams(grams))

    /** A magnitude of change (absolute), one decimal — e.g. "1.2". */
    fun magnitude(deltaGrams: Int, unit: WeightUnit): String {
        val absValue = unit.fromGrams(kotlin.math.abs(deltaGrams))
        return String.format(Locale.getDefault(), "%.1f", absValue)
    }

    /** A moving-average (Double grams) value, one decimal in the unit. */
    fun averageValue(averageGrams: Double, unit: WeightUnit): String {
        val inUnit = when (unit) {
            WeightUnit.KILOGRAMS -> averageGrams / WeightUnit.GRAMS_PER_KG
            WeightUnit.POUNDS -> averageGrams / WeightUnit.GRAMS_PER_LB
        }
        return String.format(Locale.getDefault(), "%.1f", inUnit)
    }

    /**
     * Parse a user-typed weight in [unit] to canonical grams, or null if it's not a number or falls
     * outside [MIN_GRAMS]..[MAX_GRAMS]. Accepts ',' or '.' as the decimal separator.
     */
    fun parseToGrams(text: String, unit: WeightUnit): Int? {
        val normalized = text.trim().replace(',', '.')
        val v = normalized.toDoubleOrNull() ?: return null
        if (v <= 0.0) return null
        val grams = unit.toGrams(v)
        return if (grams in MIN_GRAMS..MAX_GRAMS) grams else null
    }
}

/** Localized short unit label ("kg" / "lb"). */
@Composable
fun weightUnitLabel(unit: WeightUnit): String = stringResource(
    when (unit) {
        WeightUnit.KILOGRAMS -> R.string.weight_unit_kg
        WeightUnit.POUNDS -> R.string.weight_unit_lb
    },
)

/**
 * The localized, NEUTRAL trend sentence (e.g. "Up 0.4 kg in the last 7 days" / "Steady over the last
 * 7 days" / "Log a few more to see your trend"). Shared by the Today card and the full screen so the
 * wording stays identical.
 */
@Composable
fun weightTrendText(trend: WeightTrend?, unit: WeightUnit): String {
    if (trend == null) return stringResource(R.string.weight_trend_need_more)
    val magnitude = stringResource(R.string.weight_value, WeightFormat.magnitude(trend.deltaGrams, unit), weightUnitLabel(unit))
    return when (trend.direction) {
        TrendDirection.UP -> pluralStringResource(R.plurals.weight_trend_up, trend.overDays, magnitude, trend.overDays)
        TrendDirection.DOWN -> pluralStringResource(R.plurals.weight_trend_down, trend.overDays, magnitude, trend.overDays)
        TrendDirection.FLAT -> pluralStringResource(R.plurals.weight_trend_steady, trend.overDays, trend.overDays)
    }
}

/** The neutral trend icon + its content description, or null when there's no trend yet. */
fun weightTrendIcon(direction: TrendDirection): Pair<ImageVector, Int> = when (direction) {
    TrendDirection.UP -> Icons.AutoMirrored.Filled.TrendingUp to R.string.weight_trend_up_desc
    TrendDirection.DOWN -> Icons.AutoMirrored.Filled.TrendingDown to R.string.weight_trend_down_desc
    TrendDirection.FLAT -> Icons.AutoMirrored.Filled.TrendingFlat to R.string.weight_trend_flat_desc
}
