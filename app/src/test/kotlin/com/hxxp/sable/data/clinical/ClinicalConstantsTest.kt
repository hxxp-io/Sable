package com.hxxp.sable.data.clinical

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Verifies the age-banded regularity threshold logic (SCIENCE-FRAMEWORK.md §3/§9) and that the
 * fixed clinical constants hold their documented values. These are pure-JVM tests (no Android).
 */
class ClinicalConstantsTest {

    @Test
    fun regularity_unknownAge_usesStricterDefault() {
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(null))
    }

    @Test
    fun regularity_youngerBand_18to25_is9() {
        assertEquals(9, ClinicalConstants.regularityVariationMaxDays(18))
        assertEquals(9, ClinicalConstants.regularityVariationMaxDays(20))
        assertEquals(9, ClinicalConstants.regularityVariationMaxDays(25))
    }

    @Test
    fun regularity_olderBand_26to41_is7() {
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(26))
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(30))
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(41))
    }

    @Test
    fun regularity_outsideStudiedBand_fallsBackToDefault() {
        // Adolescents (<18) and >41 (toward perimenopause) are outside the validated FIGO bands.
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(17))
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(42))
        assertEquals(7, ClinicalConstants.regularityVariationMaxDays(55))
    }

    @Test
    fun fixedClinicalConstants_holdDocumentedValues() {
        assertEquals(24, ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS)
        assertEquals(38, ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS)
        assertEquals(8, ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS)
        assertEquals(5, ClinicalConstants.FLOW_VOLUME_NORMAL_MIN_ML)
        assertEquals(80, ClinicalConstants.FLOW_VOLUME_NORMAL_MAX_ML)
        assertEquals(6, ClinicalConstants.FERTILE_WINDOW_LENGTH_DAYS)
        assertEquals(5, ClinicalConstants.SPERM_VIABILITY_DAYS_MAX)
        assertEquals(false, ClinicalConstants.OVULATION_DAY_IS_FIXED)
        assertEquals(2, ClinicalConstants.PMDD_DIAGNOSIS_MIN_CYCLES_LOGGED)
        assertEquals(100, ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD)
        assertEquals(150, ClinicalConstants.PBAC_ANEMIA_ASSOCIATED_THRESHOLD)
    }

    @Test
    fun lutealPhase_isNotHardcodedTo14() {
        // Guardrail (SCIENCE-FRAMEWORK.md §0/§9): do NOT assume a 14-day luteal phase.
        assertEquals(12.4, ClinicalConstants.POP_MEAN_LUTEAL_DAYS, 0.0001)
    }

    @Test
    fun meanShrinkage_isTheEbDerivation_notAFreeKnob() {
        // κ_mean ≡ σ²within/σ²between under normal–normal empirical Bayes. Pinning the DERIVATION (not
        // just the value) means an edit to either SD prior that forgets κ_mean desyncs loudly here —
        // the old free-knob 4.0 (~16× off) is how every prediction centre got dragged toward 29.3.
        val derived = (ClinicalConstants.POP_WITHIN_WOMAN_SD_DAYS * ClinicalConstants.POP_WITHIN_WOMAN_SD_DAYS) /
            (ClinicalConstants.POP_BETWEEN_WOMAN_SD_DAYS * ClinicalConstants.POP_BETWEEN_WOMAN_SD_DAYS)
        assertEquals(derived, ClinicalConstants.PREDICTION_SHRINKAGE_KAPPA_MEAN, 1e-9)
    }
}
