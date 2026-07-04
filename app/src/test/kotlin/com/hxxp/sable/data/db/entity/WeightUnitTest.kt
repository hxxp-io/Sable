package com.hxxp.sable.data.db.entity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the [WeightUnit] gram↔display conversions (Task 5). Weight is stored canonically
 * as whole grams, so the property that matters is: a value the user typed, stored, and read back in the
 * SAME unit must be stable to display precision (1 decimal) — no drift on repeated re-saves.
 */
class WeightUnitTest {

    @Test
    fun fromCode_unknownOrNull_defaultsToKilograms() {
        assertEquals(WeightUnit.KILOGRAMS, WeightUnit.fromCode(null))
        assertEquals(WeightUnit.KILOGRAMS, WeightUnit.fromCode(999))
        assertEquals(WeightUnit.KILOGRAMS, WeightUnit.fromCode(1))
        assertEquals(WeightUnit.POUNDS, WeightUnit.fromCode(2))
    }

    @Test
    fun kilograms_toGrams_isExact() {
        assertEquals(65_000, WeightUnit.KILOGRAMS.toGrams(65.0))
        assertEquals(70_250, WeightUnit.KILOGRAMS.toGrams(70.25))
        assertEquals(0, WeightUnit.KILOGRAMS.toGrams(0.0))
    }

    @Test
    fun pounds_usesExactInternationalPoundFactor() {
        // 1 lb == 453.59237 g, rounded to whole grams.
        assertEquals(454, WeightUnit.POUNDS.toGrams(1.0))
        assertEquals(453_592, WeightUnit.POUNDS.toGrams(1000.0))
    }

    @Test
    fun roundTrip_kg_isStableToOneDecimal() {
        for (tenths in 300..3000) { // 30.0 kg .. 300.0 kg in 0.1 steps
            val kg = tenths / 10.0
            val back = WeightUnit.KILOGRAMS.fromGrams(WeightUnit.KILOGRAMS.toGrams(kg))
            assertEquals("kg round-trip drift at $kg", kg, roundTo1(back), 0.0001)
        }
    }

    @Test
    fun roundTrip_lb_isStableToOneDecimal() {
        for (tenths in 700..6600) { // ~70.0 lb .. 660.0 lb in 0.1 steps
            val lb = tenths / 10.0
            val back = WeightUnit.POUNDS.fromGrams(WeightUnit.POUNDS.toGrams(lb))
            assertEquals("lb round-trip drift at $lb", lb, roundTo1(back), 0.05)
        }
    }

    @Test
    fun boundaryValue_154_3lb_roundTripsCleanly() {
        val grams = WeightUnit.POUNDS.toGrams(154.3)
        assertEquals(154.3, roundTo1(WeightUnit.POUNDS.fromGrams(grams)), 0.0001)
        // And that same gram amount shown in kg is a sensible ~70.0 kg.
        assertTrue(WeightUnit.KILOGRAMS.fromGrams(grams) in 69.9..70.1)
    }

    private fun roundTo1(v: Double): Double = Math.round(v * 10.0) / 10.0
}
