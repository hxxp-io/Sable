package com.hxxp.sable.ui.common

import androidx.annotation.StringRes
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.prediction.MissedBleedAdvice

@StringRes
fun contraceptionLabelRes(type: ContraceptionType): Int = when (type) {
    ContraceptionType.NONE -> R.string.contraception_none
    ContraceptionType.COMBINED_PILL -> R.string.contraception_combined_pill
    ContraceptionType.PROGESTIN_ONLY_PILL -> R.string.contraception_progestin_pill
    ContraceptionType.HORMONAL_IUD -> R.string.contraception_hormonal_iud
    ContraceptionType.COPPER_IUD -> R.string.contraception_copper_iud
    ContraceptionType.IMPLANT -> R.string.contraception_implant
    ContraceptionType.INJECTION -> R.string.contraception_injection
    ContraceptionType.PATCH -> R.string.contraception_patch
    ContraceptionType.RING -> R.string.contraception_ring
    ContraceptionType.OTHER -> R.string.contraception_other
}

@StringRes
fun packScheduleLabelRes(schedule: PackSchedule?): Int = when (schedule) {
    PackSchedule.DAYS_21_7 -> R.string.birth_control_schedule_21_7
    PackSchedule.DAYS_24_4 -> R.string.birth_control_schedule_24_4
    PackSchedule.EXTENDED_84_7 -> R.string.birth_control_schedule_84_7
    PackSchedule.CONTINUOUS -> R.string.birth_control_schedule_continuous
    null -> R.string.birth_control_schedule_unknown
}

/** When to test after an expected bleed that didn't come. */
@StringRes
fun missedBleedAdviceRes(advice: MissedBleedAdvice): Int = when (advice) {
    MissedBleedAdvice.MONTHLY_PACK -> R.string.birth_control_missed_bleed
    MissedBleedAdvice.EXTENDED_PACK -> R.string.birth_control_missed_bleed_extended
    MissedBleedAdvice.COPPER_IUD -> R.string.birth_control_missed_period_copper_iud
    MissedBleedAdvice.GENERAL -> R.string.birth_control_missed_period
}

/** What this method usually does to bleeding. Sources: DATA-INTERCONNECTIONS §3E. */
@StringRes
fun birthControlEffectsRes(method: ContraceptionType, schedule: PackSchedule?): Int? = when (method) {
    ContraceptionType.COMBINED_PILL, ContraceptionType.PATCH, ContraceptionType.RING ->
        if (schedule == PackSchedule.EXTENDED_84_7 || schedule == PackSchedule.CONTINUOUS) {
            R.string.birth_control_effects_extended
        } else {
            R.string.birth_control_effects_combined
        }
    ContraceptionType.PROGESTIN_ONLY_PILL -> R.string.birth_control_effects_progestin_pill
    ContraceptionType.HORMONAL_IUD -> R.string.birth_control_effects_hormonal_iud
    ContraceptionType.COPPER_IUD -> R.string.birth_control_effects_copper_iud
    ContraceptionType.IMPLANT -> R.string.birth_control_effects_implant
    ContraceptionType.INJECTION -> R.string.birth_control_effects_injection
    ContraceptionType.OTHER -> R.string.birth_control_effects_other
    ContraceptionType.NONE -> null
}
