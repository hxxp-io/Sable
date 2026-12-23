package com.hxxp.sable.ui.tracker

import androidx.annotation.StringRes
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption

/**
 * The UI-layer mapping from the pure domain enums ([TrackerCategory]/[TrackerOption]) to localized
 * string resources, plus the display grouping. Kept out of the domain so the enums stay copy-free and
 * refactor-safe (CLAUDE.md: display names live in string resources).
 *
 * These `when`s are EXHAUSTIVE with no `else`: adding a category/option without a label becomes a
 * compile error, so a new tracker option can never silently render blank.
 */

/**
 * The three display groups, mapping 1:1 to Tasks 2/3/4. Every [TrackerCategory] appears in exactly one
 * group; the order here is the on-screen order. (Verified exhaustive by [trackerGroupsCoverAllCategories].)
 */
enum class TrackerGroup(
    val titleRes: Int,
    val categories: List<TrackerCategory>,
    /** Each category is one line with a + that opens its options, instead of a grid that is always open. */
    val optionsInDialog: Boolean = false,
) {
    /** Task 2 — the "status" tracker: how the body/mind is doing today. */
    STATUS(
        R.string.tracker_group_status,
        listOf(
            TrackerCategory.MOOD,
            TrackerCategory.DISCHARGE,
            TrackerCategory.SEX_DRIVE,
            TrackerCategory.SYMPTOM,
            TrackerCategory.DIGESTION,
            TrackerCategory.STOOL,
        ),
        optionsInDialog = true,
    ),

    /** Task 3 — the "activity" tracker: sexual activity, tests, and notable events. */
    ACTIVITY(
        R.string.tracker_group_activity,
        listOf(
            TrackerCategory.SEXUAL_ACTIVITY,
            TrackerCategory.PREGNANCY_TEST,
            TrackerCategory.OVULATION_TEST,
            TrackerCategory.ACTIVITY_EVENT,
        ),
    ),

    /** Task 4 — the "fitness" tracker: physical activity. */
    MOVEMENT(
        R.string.tracker_group_movement,
        listOf(TrackerCategory.FITNESS),
    ),

    ;

    companion object {
        /**
         * Categories that are DELIBERATELY not in any [TrackerGroup] because a dedicated surface renders
         * them instead — they must not also appear in the tracker grid, or the user would see the same
         * options twice on one screen.
         *
         * [TrackerCategory.FLOW_COLOR] and [TrackerCategory.FLOW_TEXTURE] are rendered by
         * `FlowColorSection`/`FlowTextureSection` directly under "Today's flow" (HomeScreen), because
         * they describe the flow and belong beside it — and because they need affordances the uniform
         * grid cannot give: tinted droplet icons and a per-section explainer. Their storage still goes
         * through the same [com.hxxp.sable.data.repository.TrackerRepository].
         *
         * `TrackerGroupingTest` asserts this set and the group lists together partition every category,
         * so a future category can still never go unrendered by accident.
         */
        val CATEGORIES_RENDERED_ELSEWHERE: Set<TrackerCategory> = setOf(
            TrackerCategory.FLOW_COLOR,
            TrackerCategory.FLOW_TEXTURE,
        )
    }
}

@StringRes
fun trackerCategoryTitleRes(category: TrackerCategory): Int = when (category) {
    TrackerCategory.MOOD -> R.string.tracker_cat_mood
    TrackerCategory.DISCHARGE -> R.string.tracker_cat_discharge
    TrackerCategory.SEX_DRIVE -> R.string.tracker_cat_sex_drive
    TrackerCategory.SYMPTOM -> R.string.tracker_cat_symptom
    TrackerCategory.DIGESTION -> R.string.tracker_cat_digestion
    TrackerCategory.STOOL -> R.string.tracker_cat_stool
    TrackerCategory.SEXUAL_ACTIVITY -> R.string.tracker_cat_sexual_activity
    TrackerCategory.PREGNANCY_TEST -> R.string.tracker_cat_pregnancy_test
    TrackerCategory.OVULATION_TEST -> R.string.tracker_cat_ovulation_test
    TrackerCategory.ACTIVITY_EVENT -> R.string.tracker_cat_activity_event
    TrackerCategory.FITNESS -> R.string.tracker_cat_fitness
    TrackerCategory.FLOW_COLOR -> R.string.flow_color_title
    TrackerCategory.FLOW_TEXTURE -> R.string.flow_texture_title
}

@StringRes
fun trackerOptionLabelRes(option: TrackerOption): Int = when (option) {
    // Mood
    TrackerOption.MOOD_HAPPY -> R.string.tracker_opt_mood_happy
    TrackerOption.MOOD_CALM -> R.string.tracker_opt_mood_calm
    TrackerOption.MOOD_ENERGETIC -> R.string.tracker_opt_mood_energetic
    TrackerOption.MOOD_CONFIDENT -> R.string.tracker_opt_mood_confident
    TrackerOption.MOOD_LOVING -> R.string.tracker_opt_mood_loving
    TrackerOption.MOOD_IRRITABLE -> R.string.tracker_opt_mood_irritable
    TrackerOption.MOOD_ANXIOUS -> R.string.tracker_opt_mood_anxious
    TrackerOption.MOOD_SAD -> R.string.tracker_opt_mood_sad
    TrackerOption.MOOD_LOW -> R.string.tracker_opt_mood_low
    TrackerOption.MOOD_MOOD_SWINGS -> R.string.tracker_opt_mood_mood_swings
    TrackerOption.MOOD_SENSITIVE -> R.string.tracker_opt_mood_sensitive
    TrackerOption.MOOD_ANGRY -> R.string.tracker_opt_mood_angry
    TrackerOption.MOOD_STRESSED -> R.string.tracker_opt_mood_stressed
    TrackerOption.MOOD_APATHETIC -> R.string.tracker_opt_mood_apathetic

    // Discharge
    TrackerOption.DISCHARGE_NONE -> R.string.tracker_opt_discharge_none
    TrackerOption.DISCHARGE_DRY -> R.string.tracker_opt_discharge_dry
    TrackerOption.DISCHARGE_STICKY -> R.string.tracker_opt_discharge_sticky
    TrackerOption.DISCHARGE_CREAMY -> R.string.tracker_opt_discharge_creamy
    TrackerOption.DISCHARGE_WATERY -> R.string.tracker_opt_discharge_watery
    TrackerOption.DISCHARGE_EGG_WHITE -> R.string.tracker_opt_discharge_egg_white
    TrackerOption.DISCHARGE_SPOTTING -> R.string.tracker_opt_discharge_spotting
    TrackerOption.DISCHARGE_CLUMPY -> R.string.tracker_opt_discharge_clumpy
    TrackerOption.DISCHARGE_UNUSUAL -> R.string.tracker_opt_discharge_unusual

    // Sex drive
    TrackerOption.SEX_DRIVE_NONE -> R.string.tracker_opt_sex_drive_none
    TrackerOption.SEX_DRIVE_LOW -> R.string.tracker_opt_sex_drive_low
    TrackerOption.SEX_DRIVE_MEDIUM -> R.string.tracker_opt_sex_drive_medium
    TrackerOption.SEX_DRIVE_HIGH -> R.string.tracker_opt_sex_drive_high

    // Symptoms
    TrackerOption.SYMPTOM_CRAMPS -> R.string.tracker_opt_symptom_cramps
    TrackerOption.SYMPTOM_HEADACHE -> R.string.tracker_opt_symptom_headache
    TrackerOption.SYMPTOM_MIGRAINE -> R.string.tracker_opt_symptom_migraine
    TrackerOption.SYMPTOM_BLOATING -> R.string.tracker_opt_symptom_bloating
    TrackerOption.SYMPTOM_FATIGUE -> R.string.tracker_opt_symptom_fatigue
    TrackerOption.SYMPTOM_BREAST_TENDERNESS -> R.string.tracker_opt_symptom_breast_tenderness
    TrackerOption.SYMPTOM_BACKACHE -> R.string.tracker_opt_symptom_backache
    TrackerOption.SYMPTOM_NAUSEA -> R.string.tracker_opt_symptom_nausea
    TrackerOption.SYMPTOM_ACNE -> R.string.tracker_opt_symptom_acne
    TrackerOption.SYMPTOM_CRAVINGS -> R.string.tracker_opt_symptom_cravings
    TrackerOption.SYMPTOM_DIZZINESS -> R.string.tracker_opt_symptom_dizziness
    TrackerOption.SYMPTOM_INSOMNIA -> R.string.tracker_opt_symptom_insomnia
    TrackerOption.SYMPTOM_HOT_FLASHES -> R.string.tracker_opt_symptom_hot_flashes
    TrackerOption.SYMPTOM_JOINT_PAIN -> R.string.tracker_opt_symptom_joint_pain
    TrackerOption.SYMPTOM_CHILLS -> R.string.tracker_opt_symptom_chills

    // Digestion
    TrackerOption.DIGESTION_NORMAL -> R.string.tracker_opt_digestion_normal
    TrackerOption.DIGESTION_BLOATED -> R.string.tracker_opt_digestion_bloated
    TrackerOption.DIGESTION_GASSY -> R.string.tracker_opt_digestion_gassy
    TrackerOption.DIGESTION_CONSTIPATED -> R.string.tracker_opt_digestion_constipated
    TrackerOption.DIGESTION_DIARRHEA -> R.string.tracker_opt_digestion_diarrhea
    TrackerOption.DIGESTION_NAUSEOUS -> R.string.tracker_opt_digestion_nauseous
    TrackerOption.DIGESTION_CRAMPING -> R.string.tracker_opt_digestion_cramping
    TrackerOption.DIGESTION_HEARTBURN -> R.string.tracker_opt_digestion_heartburn

    // Stool (Bristol)
    TrackerOption.STOOL_TYPE_1 -> R.string.tracker_opt_stool_type_1
    TrackerOption.STOOL_TYPE_2 -> R.string.tracker_opt_stool_type_2
    TrackerOption.STOOL_TYPE_3 -> R.string.tracker_opt_stool_type_3
    TrackerOption.STOOL_TYPE_4 -> R.string.tracker_opt_stool_type_4
    TrackerOption.STOOL_TYPE_5 -> R.string.tracker_opt_stool_type_5
    TrackerOption.STOOL_TYPE_6 -> R.string.tracker_opt_stool_type_6
    TrackerOption.STOOL_TYPE_7 -> R.string.tracker_opt_stool_type_7

    // Sexual activity
    TrackerOption.SEX_NONE -> R.string.tracker_opt_sex_none
    TrackerOption.SEX_PROTECTED -> R.string.tracker_opt_sex_protected
    TrackerOption.SEX_UNPROTECTED -> R.string.tracker_opt_sex_unprotected
    TrackerOption.SEX_ORAL -> R.string.tracker_opt_sex_oral
    TrackerOption.SEX_MASTURBATION -> R.string.tracker_opt_sex_masturbation
    TrackerOption.SEX_WITHDRAWAL -> R.string.tracker_opt_sex_withdrawal
    TrackerOption.SEX_HIGH_LIBIDO -> R.string.tracker_opt_sex_high_libido

    // Pregnancy test
    TrackerOption.PREGNANCY_POSITIVE -> R.string.tracker_opt_pregnancy_positive
    TrackerOption.PREGNANCY_NEGATIVE -> R.string.tracker_opt_pregnancy_negative
    TrackerOption.PREGNANCY_FAINT -> R.string.tracker_opt_pregnancy_faint
    TrackerOption.PREGNANCY_INCONCLUSIVE -> R.string.tracker_opt_pregnancy_inconclusive

    // Ovulation test
    TrackerOption.OVULATION_POSITIVE -> R.string.tracker_opt_ovulation_positive
    TrackerOption.OVULATION_NEGATIVE -> R.string.tracker_opt_ovulation_negative
    TrackerOption.OVULATION_HIGH -> R.string.tracker_opt_ovulation_high
    TrackerOption.OVULATION_PEAK -> R.string.tracker_opt_ovulation_peak

    // Life & events
    TrackerOption.ACTIVITY_TRAVEL -> R.string.tracker_opt_activity_travel
    TrackerOption.ACTIVITY_STRESS -> R.string.tracker_opt_activity_stress
    TrackerOption.ACTIVITY_ILLNESS -> R.string.tracker_opt_activity_illness
    TrackerOption.ACTIVITY_ALCOHOL -> R.string.tracker_opt_activity_alcohol
    TrackerOption.ACTIVITY_PARTY -> R.string.tracker_opt_activity_party
    TrackerOption.ACTIVITY_DATE_NIGHT -> R.string.tracker_opt_activity_date_night
    TrackerOption.ACTIVITY_MEDITATION -> R.string.tracker_opt_activity_meditation
    TrackerOption.ACTIVITY_THERAPY -> R.string.tracker_opt_activity_therapy
    TrackerOption.ACTIVITY_NEW_MEDICATION -> R.string.tracker_opt_activity_new_medication
    TrackerOption.ACTIVITY_VACCINATION -> R.string.tracker_opt_activity_vaccination
    TrackerOption.ACTIVITY_POOR_SLEEP -> R.string.tracker_opt_activity_poor_sleep
    TrackerOption.ACTIVITY_WORKED_LATE -> R.string.tracker_opt_activity_worked_late
    TrackerOption.ACTIVITY_EMERGENCY_PILL -> R.string.tracker_opt_activity_emergency_pill

    // Fitness
    TrackerOption.FITNESS_NONE -> R.string.tracker_opt_fitness_none
    TrackerOption.FITNESS_GYM -> R.string.tracker_opt_fitness_gym
    TrackerOption.FITNESS_RUNNING -> R.string.tracker_opt_fitness_running
    TrackerOption.FITNESS_WALKING -> R.string.tracker_opt_fitness_walking
    TrackerOption.FITNESS_SWIMMING -> R.string.tracker_opt_fitness_swimming
    TrackerOption.FITNESS_CYCLING -> R.string.tracker_opt_fitness_cycling
    TrackerOption.FITNESS_YOGA -> R.string.tracker_opt_fitness_yoga
    TrackerOption.FITNESS_PILATES -> R.string.tracker_opt_fitness_pilates
    TrackerOption.FITNESS_STRENGTH -> R.string.tracker_opt_fitness_strength
    TrackerOption.FITNESS_TEAM_SPORT -> R.string.tracker_opt_fitness_team_sport
    TrackerOption.FITNESS_DANCE -> R.string.tracker_opt_fitness_dance
    TrackerOption.FITNESS_HIIT -> R.string.tracker_opt_fitness_hiit
    TrackerOption.FITNESS_HIKING -> R.string.tracker_opt_fitness_hiking

    // Flow colour — one word each; the word, not the droplet tint, is what TalkBack announces and what
    // carries the meaning (WCAG 1.4.1: colour is never a lone cue).
    TrackerOption.FLOW_COLOR_BRIGHT_RED -> R.string.flow_color_bright_red
    TrackerOption.FLOW_COLOR_MAROON -> R.string.flow_color_maroon
    TrackerOption.FLOW_COLOR_BROWN -> R.string.flow_color_brown
    TrackerOption.FLOW_COLOR_BLACK -> R.string.flow_color_black
    TrackerOption.FLOW_COLOR_PINK -> R.string.flow_color_pink
    TrackerOption.FLOW_COLOR_GRAY -> R.string.flow_color_gray

    // Flow texture — single-word describers.
    TrackerOption.FLOW_TEXTURE_THICK -> R.string.flow_texture_thick
    TrackerOption.FLOW_TEXTURE_WATERY -> R.string.flow_texture_watery
    TrackerOption.FLOW_TEXTURE_CLOTTY -> R.string.flow_texture_clotty
    TrackerOption.FLOW_TEXTURE_JELLY -> R.string.flow_texture_jelly
    TrackerOption.FLOW_TEXTURE_STRINGY -> R.string.flow_texture_stringy
    TrackerOption.FLOW_TEXTURE_TISSUE -> R.string.flow_texture_tissue
}

/**
 * The full explainer body for one option — the per-option description shown in the info lightbox.
 * Separate from [trackerOptionLabelRes] because only these two categories have long-form copy.
 *
 * HONESTY CONTRACT (guardrails #5/#9, SCIENCE-FRAMEWORK.md §4/§8.6): every string this maps to
 * DESCRIBES what the word means as an observation. None attributes a cause, names a condition, certifies
 * anything as "healthy", or infers volume, cycle phase or hormone levels. The popular infographic
 * mappings ("clots = miscarriage or fibroid", "thick = normal healthy period", "jelly = high cervical
 * mucus", "watery = light flow", "black = heavy flow") are deliberately absent: the first two are cause
 * attribution and a health verdict, and the rest are unsourced or contradicted by direct measurement.
 */
@StringRes
fun flowAppearanceOptionDescriptionRes(option: TrackerOption): Int = when (option) {
    TrackerOption.FLOW_COLOR_BRIGHT_RED -> R.string.flow_color_bright_red_desc
    TrackerOption.FLOW_COLOR_MAROON -> R.string.flow_color_maroon_desc
    TrackerOption.FLOW_COLOR_BROWN -> R.string.flow_color_brown_desc
    TrackerOption.FLOW_COLOR_BLACK -> R.string.flow_color_black_desc
    TrackerOption.FLOW_COLOR_PINK -> R.string.flow_color_pink_desc
    TrackerOption.FLOW_COLOR_GRAY -> R.string.flow_color_gray_desc
    TrackerOption.FLOW_TEXTURE_THICK -> R.string.flow_texture_thick_desc
    TrackerOption.FLOW_TEXTURE_WATERY -> R.string.flow_texture_watery_desc
    TrackerOption.FLOW_TEXTURE_CLOTTY -> R.string.flow_texture_clotty_desc
    TrackerOption.FLOW_TEXTURE_JELLY -> R.string.flow_texture_jelly_desc
    TrackerOption.FLOW_TEXTURE_STRINGY -> R.string.flow_texture_stringy_desc
    TrackerOption.FLOW_TEXTURE_TISSUE -> R.string.flow_texture_tissue_desc
    // Deliberately NOT exhaustive over TrackerOption: only the two appearance categories have long-form
    // explainer copy. An `else` here is safe because the only caller iterates
    // TrackerOption.forCategory(FLOW_COLOR / FLOW_TEXTURE), and FlowAppearanceLabelsTest proves the
    // mapping is total for exactly those two categories and throws for anything else.
    else -> error("no explainer copy for $option — only FLOW_COLOR/FLOW_TEXTURE options have one")
}
