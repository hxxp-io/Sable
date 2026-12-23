package com.hxxp.sable.data.db.entity

/**
 * The unified daily-tracker model (Tasks 2–4). Each [TrackerCategory] is a fixed list of selectable
 * [TrackerOption]s the user logs per day; a selection is one row in `tracker_logs`
 * ([TrackerLogEntity]). This one model backs mood / discharge / sex-drive / symptoms / digestion /
 * stool (Task 2), sexual-activity / pregnancy-test / ovulation-test / activity-events (Task 3), and
 * fitness (Task 4) — new categories/options are added here without a schema change (the log stores
 * only the stable Int codes).
 *
 * DATA-INTEGRITY RULE (Part F, same as [FlowIntensity] et al.): [code]s are APPEND-ONLY and STABLE —
 * never reuse, repurpose, or change a code, so reordering/renaming can never corrupt existing rows.
 * Display names live in string resources (mapped in the UI), not here — the domain stays pure.
 *
 * @property singleSelect true = at most one option per day (a "radio" category: sex-drive, stool,
 *           pregnancy/ovulation test result); false = multi-select (mood, symptoms, activities, …).
 */
enum class TrackerCategory(val code: Int, val singleSelect: Boolean) {
    MOOD(1, singleSelect = false),
    DISCHARGE(2, singleSelect = false),
    SEX_DRIVE(3, singleSelect = true),
    SYMPTOM(4, singleSelect = false),
    DIGESTION(5, singleSelect = false),
    STOOL(6, singleSelect = true),          // Bristol Stool Scale 1–7
    SEXUAL_ACTIVITY(7, singleSelect = false),
    PREGNANCY_TEST(8, singleSelect = true), // a logged row = a test was taken, with that result
    OVULATION_TEST(9, singleSelect = true), // LH test result
    ACTIVITY_EVENT(10, singleSelect = false),
    FITNESS(11, singleSelect = false),

    /**
     * Menstrual flow COLOUR, as the user observed it (optional). Single-select: a clinician asks "what
     * colour is it?" and expects one predominant answer, so a radio group is the truthful shape.
     *
     * WHY THIS LIVES HERE AND NOT ON `flow_logs` — deliberate, and load-bearing:
     *  • `FlowLogEntity.intensityCode` is NOT NULL, so a colour column there could not be written on a
     *    day with no logged intensity (e.g. brown tail-end spotting) without fabricating a VOLUME datum
     *    the user never entered — which would then reach FlowHistoryCalculator and the doctor summary.
     *  • Appearance must contribute NOTHING to the validated PBAC/HMB screen or the FIGO volume axis
     *    (see the evidence note on [TrackerOption.FLOW_COLOR_BRIGHT_RED]). Keeping it in `tracker_logs`
     *    makes that isolation STRUCTURAL: PbacCalculator/FlowHistoryCalculator take List<FlowLogEntity>
     *    and can never see a tracker row, so no future edit can accidentally couple them.
     *  • Additive with NO schema change (that is this model's whole purpose), so it needs no Room
     *    migration and cannot invalidate an already-exported encrypted backup (Part F).
     *
     * Rendered by its own surface under Today's flow, NOT among the daily trackers — see
     * `TrackerGroup.CATEGORIES_RENDERED_ELSEWHERE`.
     */
    FLOW_COLOR(12, singleSelect = true),

    /**
     * Menstrual flow TEXTURE, as the user observed it (optional). Multi-select, unlike [FLOW_COLOR]:
     * textures genuinely co-occur (a day can be both clotty and stringy), and forcing one choice would
     * make the user record something untrue. Same storage rationale as [FLOW_COLOR].
     */
    FLOW_TEXTURE(13, singleSelect = false);

    companion object {
        fun fromCode(code: Int?): TrackerCategory? = code?.let { c -> entries.firstOrNull { it.code == c } }
    }
}

/**
 * Every selectable option across all tracker categories. Each carries its [category] and a [code] that
 * is STABLE and unique WITHIN its category (append-only — never reuse/repurpose). Declaration order is
 * the display order. The UI maps each to a localized label (`TrackerOption.labelRes()` in the UI layer)
 * — no user-facing copy lives in this domain enum.
 */
enum class TrackerOption(val category: TrackerCategory, val code: Int) {
    // ── Mood (multi-select) ───────────────────────────────────────────────────
    MOOD_HAPPY(TrackerCategory.MOOD, 1),
    MOOD_CALM(TrackerCategory.MOOD, 2),
    MOOD_ENERGETIC(TrackerCategory.MOOD, 3),
    MOOD_CONFIDENT(TrackerCategory.MOOD, 4),
    MOOD_LOVING(TrackerCategory.MOOD, 5),
    MOOD_IRRITABLE(TrackerCategory.MOOD, 6),
    MOOD_ANXIOUS(TrackerCategory.MOOD, 7),
    MOOD_SAD(TrackerCategory.MOOD, 8),
    MOOD_LOW(TrackerCategory.MOOD, 9),
    MOOD_MOOD_SWINGS(TrackerCategory.MOOD, 10),
    MOOD_SENSITIVE(TrackerCategory.MOOD, 11),
    MOOD_ANGRY(TrackerCategory.MOOD, 12),
    MOOD_STRESSED(TrackerCategory.MOOD, 13),
    MOOD_APATHETIC(TrackerCategory.MOOD, 14),

    // ── Vaginal discharge (multi-select) ──────────────────────────────────────
    DISCHARGE_NONE(TrackerCategory.DISCHARGE, 1),
    DISCHARGE_DRY(TrackerCategory.DISCHARGE, 2),
    DISCHARGE_STICKY(TrackerCategory.DISCHARGE, 3),
    DISCHARGE_CREAMY(TrackerCategory.DISCHARGE, 4),
    DISCHARGE_WATERY(TrackerCategory.DISCHARGE, 5),
    DISCHARGE_EGG_WHITE(TrackerCategory.DISCHARGE, 6),
    DISCHARGE_SPOTTING(TrackerCategory.DISCHARGE, 7),
    DISCHARGE_CLUMPY(TrackerCategory.DISCHARGE, 8),
    DISCHARGE_UNUSUAL(TrackerCategory.DISCHARGE, 9),

    // ── Sex drive (single-select) ─────────────────────────────────────────────
    SEX_DRIVE_NONE(TrackerCategory.SEX_DRIVE, 1),
    SEX_DRIVE_LOW(TrackerCategory.SEX_DRIVE, 2),
    SEX_DRIVE_MEDIUM(TrackerCategory.SEX_DRIVE, 3),
    SEX_DRIVE_HIGH(TrackerCategory.SEX_DRIVE, 4),

    // ── Menstruation symptoms (multi-select) ──────────────────────────────────
    SYMPTOM_CRAMPS(TrackerCategory.SYMPTOM, 1),
    SYMPTOM_HEADACHE(TrackerCategory.SYMPTOM, 2),
    SYMPTOM_MIGRAINE(TrackerCategory.SYMPTOM, 3),
    SYMPTOM_BLOATING(TrackerCategory.SYMPTOM, 4),
    SYMPTOM_FATIGUE(TrackerCategory.SYMPTOM, 5),
    SYMPTOM_BREAST_TENDERNESS(TrackerCategory.SYMPTOM, 6),
    SYMPTOM_BACKACHE(TrackerCategory.SYMPTOM, 7),
    SYMPTOM_NAUSEA(TrackerCategory.SYMPTOM, 8),
    SYMPTOM_ACNE(TrackerCategory.SYMPTOM, 9),
    SYMPTOM_CRAVINGS(TrackerCategory.SYMPTOM, 10),
    SYMPTOM_DIZZINESS(TrackerCategory.SYMPTOM, 11),
    SYMPTOM_INSOMNIA(TrackerCategory.SYMPTOM, 12),
    SYMPTOM_HOT_FLASHES(TrackerCategory.SYMPTOM, 13),
    SYMPTOM_JOINT_PAIN(TrackerCategory.SYMPTOM, 14),
    SYMPTOM_CHILLS(TrackerCategory.SYMPTOM, 15),

    // ── Digestion (multi-select) ──────────────────────────────────────────────
    DIGESTION_NORMAL(TrackerCategory.DIGESTION, 1),
    DIGESTION_BLOATED(TrackerCategory.DIGESTION, 2),
    DIGESTION_GASSY(TrackerCategory.DIGESTION, 3),
    DIGESTION_CONSTIPATED(TrackerCategory.DIGESTION, 4),
    DIGESTION_DIARRHEA(TrackerCategory.DIGESTION, 5),
    DIGESTION_NAUSEOUS(TrackerCategory.DIGESTION, 6),
    DIGESTION_CRAMPING(TrackerCategory.DIGESTION, 7),
    DIGESTION_HEARTBURN(TrackerCategory.DIGESTION, 8),

    // ── Stool (single-select, Bristol Stool Scale 1–7) ────────────────────────
    STOOL_TYPE_1(TrackerCategory.STOOL, 1), // separate hard lumps
    STOOL_TYPE_2(TrackerCategory.STOOL, 2), // lumpy, sausage-shaped
    STOOL_TYPE_3(TrackerCategory.STOOL, 3), // sausage with cracks
    STOOL_TYPE_4(TrackerCategory.STOOL, 4), // smooth, soft sausage
    STOOL_TYPE_5(TrackerCategory.STOOL, 5), // soft blobs
    STOOL_TYPE_6(TrackerCategory.STOOL, 6), // mushy, ragged edges
    STOOL_TYPE_7(TrackerCategory.STOOL, 7), // liquid

    // ── Sexual activity (multi-select) ────────────────────────────────────────
    SEX_NONE(TrackerCategory.SEXUAL_ACTIVITY, 1),
    SEX_PROTECTED(TrackerCategory.SEXUAL_ACTIVITY, 2),
    SEX_UNPROTECTED(TrackerCategory.SEXUAL_ACTIVITY, 3),
    SEX_ORAL(TrackerCategory.SEXUAL_ACTIVITY, 4),
    SEX_MASTURBATION(TrackerCategory.SEXUAL_ACTIVITY, 5),
    SEX_WITHDRAWAL(TrackerCategory.SEXUAL_ACTIVITY, 6),
    SEX_HIGH_LIBIDO(TrackerCategory.SEXUAL_ACTIVITY, 7),

    // ── Pregnancy test (single-select result) ─────────────────────────────────
    PREGNANCY_POSITIVE(TrackerCategory.PREGNANCY_TEST, 1),
    PREGNANCY_NEGATIVE(TrackerCategory.PREGNANCY_TEST, 2),
    PREGNANCY_FAINT(TrackerCategory.PREGNANCY_TEST, 3),
    PREGNANCY_INCONCLUSIVE(TrackerCategory.PREGNANCY_TEST, 4),

    // ── Ovulation (LH) test (single-select result) ────────────────────────────
    OVULATION_POSITIVE(TrackerCategory.OVULATION_TEST, 1),
    OVULATION_NEGATIVE(TrackerCategory.OVULATION_TEST, 2),
    OVULATION_HIGH(TrackerCategory.OVULATION_TEST, 3),
    OVULATION_PEAK(TrackerCategory.OVULATION_TEST, 4),

    // ── Activities & events (multi-select) ────────────────────────────────────
    ACTIVITY_TRAVEL(TrackerCategory.ACTIVITY_EVENT, 1),
    ACTIVITY_STRESS(TrackerCategory.ACTIVITY_EVENT, 2),
    ACTIVITY_ILLNESS(TrackerCategory.ACTIVITY_EVENT, 3),
    ACTIVITY_ALCOHOL(TrackerCategory.ACTIVITY_EVENT, 4),
    ACTIVITY_PARTY(TrackerCategory.ACTIVITY_EVENT, 5),
    ACTIVITY_DATE_NIGHT(TrackerCategory.ACTIVITY_EVENT, 6),
    ACTIVITY_MEDITATION(TrackerCategory.ACTIVITY_EVENT, 7),
    ACTIVITY_THERAPY(TrackerCategory.ACTIVITY_EVENT, 8),
    ACTIVITY_NEW_MEDICATION(TrackerCategory.ACTIVITY_EVENT, 9),
    ACTIVITY_VACCINATION(TrackerCategory.ACTIVITY_EVENT, 10),
    ACTIVITY_POOR_SLEEP(TrackerCategory.ACTIVITY_EVENT, 11),
    ACTIVITY_WORKED_LATE(TrackerCategory.ACTIVITY_EVENT, 12),
    /** Can shift the next period, so the cycle it falls in is left out of estimates (CycleForecaster). */
    ACTIVITY_EMERGENCY_PILL(TrackerCategory.ACTIVITY_EVENT, 13),

    // ── Fitness / physical activity (multi-select) ────────────────────────────
    FITNESS_NONE(TrackerCategory.FITNESS, 1),
    FITNESS_GYM(TrackerCategory.FITNESS, 2),
    FITNESS_RUNNING(TrackerCategory.FITNESS, 3),
    FITNESS_WALKING(TrackerCategory.FITNESS, 4),
    FITNESS_SWIMMING(TrackerCategory.FITNESS, 5),
    FITNESS_CYCLING(TrackerCategory.FITNESS, 6),
    FITNESS_YOGA(TrackerCategory.FITNESS, 7),
    FITNESS_PILATES(TrackerCategory.FITNESS, 8),
    FITNESS_STRENGTH(TrackerCategory.FITNESS, 9),
    FITNESS_TEAM_SPORT(TrackerCategory.FITNESS, 10),
    FITNESS_DANCE(TrackerCategory.FITNESS, 11),
    FITNESS_HIIT(TrackerCategory.FITNESS, 12),
    FITNESS_HIKING(TrackerCategory.FITNESS, 13),

    // ── Flow colour (single-select) ────────────────────────────────────────────
    // [WEAK EVIDENCE] (guardrail #9). These are OBSERVATION VOCABULARY ONLY. Menstrual blood colour is
    // not a validated clinical signal: a systematic review of menstrual-cycle measurement instruments
    // reports verbatim that "No instruments measured blood color" (Mackenzie et al., PLoS One 2024), and
    // colour appears in no FIGO System 1 axis (Munro 2018), no ACOG Committee Opinion 651 parameter, and
    // no NICE NG88 history item. The only genuinely established part is the ex-vivo haemoglobin
    // oxidation sequence that darkens blood over time (Bremmer et al. 2011) — which describes a
    // DIRECTION and cannot be read backwards as residence time, volume, cycle phase, or health.
    // CONSEQUENCE, enforced by construction: these codes feed NO prediction, NO PBAC/HMB score, NO
    // CycleFlag, and no phase inference. Declaration order is display order (most-logged first).
    FLOW_COLOR_BRIGHT_RED(TrackerCategory.FLOW_COLOR, 1),
    FLOW_COLOR_MAROON(TrackerCategory.FLOW_COLOR, 2),
    FLOW_COLOR_BROWN(TrackerCategory.FLOW_COLOR, 3),
    FLOW_COLOR_BLACK(TrackerCategory.FLOW_COLOR, 4),
    FLOW_COLOR_PINK(TrackerCategory.FLOW_COLOR, 5),
    // Gray is the only COLOUR with a real clinical thread — a thin gray-white discharge is one of the
    // Amsel criteria — but it is capped at "worth mentioning, especially alongside an unusual smell,
    // itching or soreness" and NEVER names a condition: Amsel needs ≥3 of 4 criteria and most
    // bacterial vaginosis is asymptomatic (Koumans et al. 2007), so appearance alone establishes
    // nothing. (Two TEXTURE options also carry a nudge — see FLOW_TEXTURE_CLOTTY/TISSUE below.)
    // Deliberately NO "orange": no source at any tier describes orange menstrual blood, and every
    // consumer source attributes it to an infection, so the swatch could not ship with honest copy
    // attached. Retiring a code is allowed; reusing one is not — so orange has no code at all.
    FLOW_COLOR_GRAY(TrackerCategory.FLOW_COLOR, 6),

    // ── Flow texture (multi-select) ───────────────────────────────────────────
    // [WEAK EVIDENCE] (guardrail #9), same standing as flow colour, with one exception noted below.
    // The popular "what it means" mappings are NOT reproduced anywhere in this app: two of them are
    // disconfirmed in direction ("jelly = high cervical mucus" — the major non-blood component of
    // menstrual discharge is endometrial tissue fluid, not cervical secretion (Fraser 1985), and mucus
    // is thinnest/most profuse around ovulation, not menstruation; and "watery = light flow", which
    // would let an ungraded texture cue stand in for the validated volume screen).
    // THE EXCEPTION — CLOTS: clot SIZE is the one appearance feature with real standing, because it is a
    // scored item in the PBAC instrument. Sable ALREADY captures it properly as [ClotSize], whose
    // small/large boundary is the ~1 cm the UI states, feeding the PBAC screen via ClinicalConstants.
    // [FLOW_TEXTURE_CLOTTY] therefore records only the user's word for the texture, is scored NOWHERE,
    // and its explainer points the user at the sized clot field — so this can never become a second,
    // weaker, unsized clot signal. (No size threshold is quoted here on purpose: the only size constants
    // Sable ships are ClotSize's own, and inventing a second figure in a comment is how thresholds drift.)
    FLOW_TEXTURE_THICK(TrackerCategory.FLOW_TEXTURE, 1),
    FLOW_TEXTURE_WATERY(TrackerCategory.FLOW_TEXTURE, 2),
    FLOW_TEXTURE_CLOTTY(TrackerCategory.FLOW_TEXTURE, 3),
    FLOW_TEXTURE_JELLY(TrackerCategory.FLOW_TEXTURE, 4),
    FLOW_TEXTURE_STRINGY(TrackerCategory.FLOW_TEXTURE, 5),
    FLOW_TEXTURE_TISSUE(TrackerCategory.FLOW_TEXTURE, 6);

    companion object {
        /** Options for a category, in declaration (display) order. */
        fun forCategory(category: TrackerCategory): List<TrackerOption> = entries.filter { it.category == category }

        /** Resolve a stored (category_code, option_code) back to the option, or null if unknown (forward-compat). */
        fun fromCodes(categoryCode: Int, optionCode: Int): TrackerOption? =
            entries.firstOrNull { it.category.code == categoryCode && it.code == optionCode }
    }
}
