package com.hxxp.sable.data.db.entity

/**
 * Persisted enums for Sable.
 *
 * DATA-INTEGRITY RULE (Part F): every persisted enum carries an explicit, STABLE integer
 * [code]. We store the code — never the ordinal and never the constant name — so that
 * reordering or renaming constants during refactors can NEVER corrupt existing rows.
 *
 *   • Codes are APPEND-ONLY. Never reuse or repurpose a code. Never change a value's code.
 *   • Adding a new value = pick the next unused code. Removing one = retire its code (leave a gap),
 *     never hand it to a different meaning.
 *   • Unknown codes decode to null via each enum's `fromCode()` companion (there are NO Room
 *     TypeConverters — the codes are stored as raw Int columns and mapped in the domain layer), so a
 *     DB written by a newer app version degrades gracefully rather than crashing an older one.
 */

/** Flow intensity for a single day. Ordered lightest→heaviest by [code] for convenience only. */
enum class FlowIntensity(val code: Int) {
    SPOTTING(1),
    LIGHT(2),
    MEDIUM(3),
    HEAVY(4),
    FLOODING(5);

    companion object {
        fun fromCode(code: Int?): FlowIntensity? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/** Presence/size of clots on a given day. LARGE + hourly soaking is an HMB signal (SCIENCE §5). */
enum class ClotSize(val code: Int) {
    NONE(1),
    SMALL(2),   // < ~1 cm (coin-sized or smaller)
    LARGE(3);   // ≥ ~1 cm

    companion object {
        fun fromCode(code: Int?): ClotSize? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/** Menstrual product type (optional). Extensible; used later for PBAC-style volume estimates. */
enum class ProductType(val code: Int) {
    PAD(1),
    TAMPON(2),
    CUP(3),
    PERIOD_UNDERWEAR(4),
    DISC(5),
    OTHER(99);

    companion object {
        fun fromCode(code: Int?): ProductType? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/** Category for a customizable symptom/mood entry (Tier 1 #3). */
enum class SymptomCategory(val code: Int) {
    PHYSICAL(1),
    MOOD(2);

    companion object {
        fun fromCode(code: Int?): SymptomCategory? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * Hormonal-contraception context (optional, in UserProfile). Withdrawal bleeds under combined
 * hormonal methods are NOT true menstruation (CLAUDE.md §B.2); prediction/flag logic must treat
 * them accordingly. NONE is explicit so "not set" (null) and "user says none" are distinguishable.
 */
enum class ContraceptionType(val code: Int) {
    NONE(1),
    COMBINED_PILL(2),
    PROGESTIN_ONLY_PILL(3),
    HORMONAL_IUD(4),
    COPPER_IUD(5),          // non-hormonal; included for completeness
    IMPLANT(6),
    INJECTION(7),
    PATCH(8),
    RING(9),
    OTHER(99);

    /**
     * True for hormonal methods whose bleeding follows the METHOD rather than a natural cycle (CLAUDE.md
     * §B.2; DATA-INTERCONNECTIONS.md E6 "masking gate"). This is about bleeding, not ovulation: many people
     * still ovulate on a hormonal IUD or an older progestin-only pill. Cycle-length,
     * regularity and ovulation insights don't apply on these, so the Insights surface relabels/suppresses
     * them. NONE and the non-hormonal COPPER_IUD leave the natural cycle intact; OTHER is unknown and is
     * treated as NON-masking (conservative — we never suppress a real cycle on a guess).
     */
    val masksMenstruation: Boolean
        get() = when (this) {
            COMBINED_PILL, PROGESTIN_ONLY_PILL, HORMONAL_IUD, IMPLANT, INJECTION, PATCH, RING -> true
            NONE, COPPER_IUD, OTHER -> false
        }

    /**
     * R4/A5 (`contraception-aware-prediction-mode`): methods with NO estrogen scheduling produce
     * unpredictable breakthrough bleeding — no calendar can honestly guess a date, so the prediction
     * surfaces suppress the countdown/window entirely and show a descriptive pattern instead.
     * Combined methods (pill/patch/ring) are deliberately FALSE here: their withdrawal bleed is
     * scheduled by the pack, so a (relabelled) window remains honest. OTHER stays false — an unknown
     * method must not silently strip a feature the user may rely on (conservative, matches
     * [masksMenstruation]'s treatment of OTHER).
     */
    val suppressesCyclePrediction: Boolean
        get() = when (this) {
            PROGESTIN_ONLY_PILL, HORMONAL_IUD, IMPLANT, INJECTION -> true
            NONE, COMBINED_PILL, PATCH, RING, COPPER_IUD, OTHER -> false
        }

    /** Taken in packs or cycles with an optional hormone-free break, so a [PackSchedule] applies. */
    val hasPackSchedule: Boolean get() = this == COMBINED_PILL || this == PATCH || this == RING

    companion object {
        fun fromCode(code: Int?): ContraceptionType? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * How the combined pill, patch or ring is taken: days with hormones, then days without. Bleeding normally
 * comes in the days without, so this is what sets its timing. "Not sure" is stored as null.
 */
enum class PackSchedule(val code: Int) {
    DAYS_21_7(1),
    DAYS_24_4(2),
    EXTENDED_84_7(3),
    CONTINUOUS(4); // no planned break, so no planned bleed

    companion object {
        fun fromCode(code: Int?): PackSchedule? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * Display unit for body weight (Task 5). Weight is STORED canonically as an integer number of grams
 * ([com.hxxp.sable.data.db.entity.WeightLogEntity.weightGrams]) so all trend math is unit-independent;
 * this enum only governs how a value is shown and parsed at the UI edge. Persisted as a stable code on
 * the user profile; null decodes to [KILOGRAMS] (the metric default; the UI may seed LB by locale).
 *
 * Conversions use the exact international-pound factor (1 lb = 453.59237 g), so a value entered in one
 * unit and read back in the same unit is stable to display precision.
 */
enum class WeightUnit(val code: Int) {
    KILOGRAMS(1),
    POUNDS(2);

    /** Convert a canonical gram amount into this unit's display value. */
    fun fromGrams(grams: Int): Double = when (this) {
        KILOGRAMS -> grams / GRAMS_PER_KG
        POUNDS -> grams / GRAMS_PER_LB
    }

    /** Convert a value expressed in this unit back to canonical whole grams (rounded). */
    fun toGrams(value: Double): Int = when (this) {
        KILOGRAMS -> Math.round(value * GRAMS_PER_KG).toInt()
        POUNDS -> Math.round(value * GRAMS_PER_LB).toInt()
    }

    companion object {
        const val GRAMS_PER_KG: Double = 1000.0
        const val GRAMS_PER_LB: Double = 453.59237

        fun fromCode(code: Int?): WeightUnit = code?.let { c -> entries.firstOrNull { it.code == c } } ?: KILOGRAMS
    }
}

/**
 * Where a biometric reading came from (Tasks 6/7). MANUAL = the user typed it; HEALTH_CONNECT = ingested
 * (read-only, opt-in, foreground) from the on-device Health Connect provider. Stored so an HC re-sync can
 * respect a manually-typed value and so an opt-out can purge only the HC-sourced rows.
 */
enum class DataSource(val code: Int) {
    MANUAL(1),
    HEALTH_CONNECT(2);

    companion object {
        fun fromCode(code: Int?): DataSource? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * Display unit for basal body temperature (Task 6). Like [WeightUnit], temperature is STORED canonically
 * as an integer number of MILLI-degrees-Celsius (e.g. 36.50 °C = 36500) so all math is exact and
 * unit-independent; this enum only governs display/parse at the UI edge. Persisted as a stable code on
 * the user profile; null decodes to [CELSIUS] (the default; the UI may seed °F by locale).
 */
enum class TemperatureUnit(val code: Int) {
    CELSIUS(1),
    FAHRENHEIT(2);

    /** Convert a canonical milli-Celsius amount into this unit's display value. */
    fun fromMilliCelsius(milliC: Int): Double = when (this) {
        CELSIUS -> milliC / 1000.0
        FAHRENHEIT -> (milliC / 1000.0) * 9.0 / 5.0 + 32.0
    }

    /** Convert a value expressed in this unit back to canonical whole milli-Celsius (rounded). */
    fun toMilliCelsius(value: Double): Int = when (this) {
        CELSIUS -> Math.round(value * 1000.0).toInt()
        FAHRENHEIT -> Math.round((value - 32.0) * 5.0 / 9.0 * 1000.0).toInt()
    }

    companion object {
        fun fromCode(code: Int?): TemperatureUnit = code?.let { c -> entries.firstOrNull { it.code == c } } ?: CELSIUS
    }
}

/**
 * Body site of a basal-temperature reading (Task 6). Codes match Health Connect's stable
 * `BodyTemperatureMeasurementLocation` integer constants EXACTLY (0-based, unlike Sable's other enums)
 * so an ingested HC value maps 1:1 with no translation table. The site matters clinically: oral vs
 * vaginal BBT differ in absolute value, so it is stored for fertility context.
 */
enum class BbtMeasurementLocation(val code: Int) {
    UNKNOWN(0),
    ARMPIT(1),
    FINGER(2),
    FOREHEAD(3),
    MOUTH(4),
    RECTUM(5),
    TEMPORAL_ARTERY(6),
    TOE(7),
    EAR(8),
    WRIST(9),
    VAGINA(10);

    companion object {
        fun fromCode(code: Int?): BbtMeasurementLocation? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * Light/dark selection for the app theme (Settings → Appearance). SYSTEM follows the device setting.
 * Stored as a stable code on the user profile; null decodes to [SYSTEM] (the sensible default).
 */
enum class DarkModePref(val code: Int) {
    SYSTEM(1),
    LIGHT(2),
    DARK(3);

    companion object {
        fun fromCode(code: Int?): DarkModePref = code?.let { c -> entries.firstOrNull { it.code == c } } ?: SYSTEM
    }
}
