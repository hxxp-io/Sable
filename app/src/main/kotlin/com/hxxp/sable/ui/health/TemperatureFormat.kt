package com.hxxp.sable.ui.health

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.TemperatureUnit
import java.util.Locale

/**
 * UI-edge formatting + input bounds for basal body temperature (Task 6). Storage is canonical
 * milli-Celsius; the user sees/types their chosen [TemperatureUnit]. °C shows 2 decimals (BBT shifts of
 * ~0.05 °C are meaningful); °F shows 1. Parsing accepts either decimal separator.
 */
object TemperatureFormat {

    /** Sane human basal-temperature bounds for input validation, canonical milli-Celsius (34–42 °C). */
    const val MIN_MILLI_C: Int = 34_000
    const val MAX_MILLI_C: Int = 42_000

    fun value(milliC: Int, unit: TemperatureUnit): String {
        val v = unit.fromMilliCelsius(milliC)
        val pattern = if (unit == TemperatureUnit.CELSIUS) "%.2f" else "%.1f"
        return String.format(Locale.getDefault(), pattern, v)
    }

    /**
     * Parse a typed temperature in [unit] to canonical milli-Celsius, or null if it isn't a number or is
     * outside [MIN_MILLI_C]..[MAX_MILLI_C]. Accepts ',' or '.'.
     */
    fun parseToMilliC(text: String, unit: TemperatureUnit): Int? {
        val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        val milliC = unit.toMilliCelsius(v)
        return if (milliC in MIN_MILLI_C..MAX_MILLI_C) milliC else null
    }
}

/** Localized short unit label ("°C" / "°F"). */
@Composable
fun temperatureUnitLabel(unit: TemperatureUnit): String = stringResource(
    when (unit) {
        TemperatureUnit.CELSIUS -> R.string.temp_unit_c
        TemperatureUnit.FAHRENHEIT -> R.string.temp_unit_f
    },
)
