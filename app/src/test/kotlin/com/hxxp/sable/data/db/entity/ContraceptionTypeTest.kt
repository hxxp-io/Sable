package com.hxxp.sable.data.db.entity

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The masking gate (E6): hormonal methods mask true menstruation; NONE / copper IUD / OTHER do not. */
class ContraceptionTypeTest {

    @Test
    fun hormonalMethods_maskMenstruation() {
        listOf(
            ContraceptionType.COMBINED_PILL,
            ContraceptionType.PROGESTIN_ONLY_PILL,
            ContraceptionType.HORMONAL_IUD,
            ContraceptionType.IMPLANT,
            ContraceptionType.INJECTION,
            ContraceptionType.PATCH,
            ContraceptionType.RING,
        ).forEach { assertTrue(it.name, it.masksMenstruation) }
    }

    @Test
    fun naturalCycle_andUnknown_doNotMask() {
        // COPPER_IUD is non-hormonal; OTHER is unknown → conservative non-masking (don't suppress a real cycle).
        listOf(ContraceptionType.NONE, ContraceptionType.COPPER_IUD, ContraceptionType.OTHER)
            .forEach { assertFalse(it.name, it.masksMenstruation) }
    }

    @Test
    fun progestinOnlyClass_suppressesPrediction_combinedClassKeepsItsWindow() {
        // R4/A5: no estrogen scheduling → breakthrough bleeding no calendar can honestly predict.
        listOf(
            ContraceptionType.PROGESTIN_ONLY_PILL,
            ContraceptionType.HORMONAL_IUD,
            ContraceptionType.IMPLANT,
            ContraceptionType.INJECTION,
        ).forEach { assertTrue(it.name, it.suppressesCyclePrediction) }
        // Combined methods have a pack-scheduled withdrawal bleed → the (relabelled) window stays honest.
        // NONE/copper/OTHER predict the natural cycle.
        listOf(
            ContraceptionType.COMBINED_PILL, ContraceptionType.PATCH, ContraceptionType.RING,
            ContraceptionType.NONE, ContraceptionType.COPPER_IUD, ContraceptionType.OTHER,
        ).forEach { assertFalse(it.name, it.suppressesCyclePrediction) }
    }

    @Test
    fun everySuppressingMethod_alsoMasks() {
        // Routing sanity: suppression is strictly a subset of masking — a method that suppresses the
        // window but wasn't relabelling bleeds would contradict itself on screen.
        ContraceptionType.entries.filter { it.suppressesCyclePrediction }
            .forEach { assertTrue(it.name, it.masksMenstruation) }
    }
}
