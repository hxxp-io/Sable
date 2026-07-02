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

    companion object {
        fun fromCode(code: Int?): ContraceptionType? = code?.let { c -> entries.firstOrNull { it.code == c } }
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
