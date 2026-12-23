package com.hxxp.sable.data.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.hxxp.sable.R
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.domain.cycle.CycleFlagCode
import com.hxxp.sable.domain.cycle.HmbTier
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.ui.common.contraceptionLabelRes
import com.hxxp.sable.ui.common.packScheduleLabelRes
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Renders a [DoctorSummaryContent] as a clean, human-readable PDF (INSIGHTS-PLAN Phase 5.1) using the
 * platform [PdfDocument] — no new dependency, nothing leaves the process. The caller supplies the
 * [OutputStream] (a user-chosen SAF document), so this class never picks a path itself: the export is
 * user-initiated by construction (Part E's sanctioned plaintext artifact).
 *
 * All copy comes from string resources (localization + single-source wording); every clinical number in
 * the text arrives as an argument from [ClinicalConstants]. Flags reuse the SAME string ids the Insights
 * cards render, so the printed "why" can never diverge from the on-screen one.
 */
class DoctorSummaryPdfWriter(private val context: Context) {

    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    fun write(content: DoctorSummaryContent, out: OutputStream) {
        val doc = PdfDocument()
        var pageNumber = 0
        fun newPage() = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, ++pageNumber).create())
        var page = newPage()
        var y = MARGIN

        val titlePaint = Paint().apply { textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val headingPaint = Paint().apply { textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val bodyPaint = Paint().apply { textSize = 11f }
        val smallPaint = Paint().apply { textSize = 9f }
        val maxWidth = PAGE_WIDTH - 2 * MARGIN

        fun ensureRoom(needed: Float) {
            if (y + needed > PAGE_HEIGHT - MARGIN) {
                doc.finishPage(page)
                page = newPage()
                y = MARGIN
            }
        }

        // Greedy word-wrap via Paint.measureText: the flag/HMB "why" sentences run well past one A4
        // line, and a clipped tail would silently drop clinically load-bearing words ("…is typical").
        fun wrapped(text: String, paint: Paint): List<String> {
            val lines = mutableListOf<String>()
            var current = StringBuilder()
            for (word in text.split(" ")) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                    current = StringBuilder(candidate)
                } else {
                    lines += current.toString()
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) lines += current.toString()
            return lines
        }

        fun line(text: String, paint: Paint, gapAfter: Float = 6f) {
            val segments = wrapped(text, paint)
            segments.forEachIndexed { index, segment ->
                ensureRoom(paint.textSize + LINE_SPACING)
                y += paint.textSize
                page.canvas.drawText(segment, MARGIN, y, paint)
                y += if (index == segments.lastIndex) gapAfter else LINE_SPACING
            }
        }

        fun gap(h: Float = 10f) {
            y += h
        }

        fun date(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFormat)
        fun s(id: Int, vararg args: Any): String = context.getString(id, *args)

        // ── Header ─────────────────────────────────────────────────────────
        line(s(R.string.export_title), titlePaint, 8f)
        line(s(R.string.export_generated, date(content.generatedEpochDay)), smallPaint, 2f)
        content.firstLoggedEpochDay?.let {
            line(s(R.string.export_range, date(it), date(content.generatedEpochDay)), smallPaint, 2f)
        }
        line(s(R.string.export_self_reported), smallPaint)
        if (content.maskingActive) line(s(R.string.export_masking_note), smallPaint)
        gap()

        // ── The four vital signs ───────────────────────────────────────────
        line(s(R.string.export_section_summary), headingPaint)
        line(
            content.typicalCycleLengthDays?.let {
                s(
                    R.string.export_cycle_length, it,
                    content.cycleLengthMinDays ?: it, content.cycleLengthMaxDays ?: it,
                    ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS, ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS,
                )
            } ?: s(R.string.export_not_enough_data, s(R.string.export_label_cycle_length)),
            bodyPaint,
        )
        line(
            content.cycleLengthVariationDays?.let {
                s(
                    if (content.isRegular == true) R.string.export_regular else R.string.export_irregular,
                    it, content.regularityThresholdDays,
                )
            } ?: s(R.string.export_not_enough_data, s(R.string.export_label_regularity)),
            bodyPaint,
        )
        line(
            content.typicalBleedingDurationDays?.let {
                s(
                    if (content.maskingActive) R.string.export_duration_masked else R.string.export_duration, it,
                    content.bleedingDurationMinDays ?: it, content.bleedingDurationMaxDays ?: it,
                    ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS,
                )
            } ?: s(R.string.export_not_enough_data, s(R.string.export_label_duration)),
            bodyPaint,
        )
        line(
            content.typicalFlowPeak?.let { s(R.string.export_flow, flowName(it)) }
                ?: s(R.string.export_not_enough_data, s(R.string.export_label_flow)),
            bodyPaint,
        )
        if (content.someLeftOut) line(s(R.string.export_left_out), smallPaint)
        gap()

        // ── Birth control ──────────────────────────────────────────────────
        if (content.birthControl.isNotEmpty()) {
            line(s(R.string.export_section_birth_control), headingPaint)
            content.birthControl.forEach { use ->
                val method = s(contraceptionLabelRes(use.method))
                val name = use.schedule?.let { s(R.string.export_birth_control_schedule, method, s(packScheduleLabelRes(it))) }
                    ?: method
                val start = use.startEpochDay?.let(::date) ?: s(R.string.export_birth_control_start_unknown)
                val end = use.endEpochDay
                line(
                    when {
                        end == null -> s(R.string.export_birth_control_current, name, start)
                        use.method == ContraceptionType.INJECTION -> s(R.string.export_birth_control_injection, name, start, date(end))
                        else -> s(R.string.export_birth_control_past, name, start, date(end))
                    },
                    bodyPaint,
                    3f,
                )
            }
            gap()
        }

        // ── Flags + HMB (the safety layer) ─────────────────────────────────
        line(s(R.string.export_section_flags), headingPaint)
        if (content.flags.isEmpty() && (content.latestHmb == null || content.latestHmb.tier == HmbTier.BELOW_SCREEN)) {
            line(s(R.string.export_no_flags), bodyPaint)
        } else {
            content.flags.forEach { flag ->
                val why = when (flag.code) {
                    CycleFlagCode.CYCLE_SHORT ->
                        s(R.string.insights_flag_cycle_short_why, flag.affectedCount, flag.consideredCount, flag.thresholdDays)
                    CycleFlagCode.CYCLE_LONG ->
                        s(R.string.insights_flag_cycle_long_why, flag.affectedCount, flag.consideredCount, flag.thresholdDays)
                    CycleFlagCode.IRREGULAR ->
                        s(R.string.insights_flag_irregular_why, flag.consideredCount, flag.observedVariationDays ?: 0, flag.thresholdDays)
                    CycleFlagCode.PROLONGED_BLEEDING -> s(
                        if (content.maskingActive) R.string.insights_flag_prolonged_why_masked
                        else R.string.insights_flag_prolonged_why,
                        flag.affectedCount, flag.consideredCount, flag.thresholdDays,
                    )
                }
                line("• $why", bodyPaint)
            }
            content.latestHmb?.takeIf { it.tier != HmbTier.BELOW_SCREEN }?.let { hmb ->
                val atLeast = if (hmb.isLowerBound) s(R.string.insights_hmb_at_least) else ""
                line(
                    "• " + s(
                        if (content.maskingActive) R.string.insights_hmb_why_masked else R.string.insights_hmb_why,
                        atLeast, hmb.score, ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD,
                    ),
                    bodyPaint,
                )
                // The PBAC bullet is a screen with a study-dependent cutoff, not a FIGO range — it keeps
                // its own on-screen caveat here so the printed claim is hedged exactly like the card.
                line("  " + s(R.string.insights_hmb_screen_note), smallPaint)
            }
        }
        line(s(R.string.export_flags_disclaimer), smallPaint)
        gap()

        // ── Recent data tables ─────────────────────────────────────────────
        fun <T> table(headingId: Int, rows: List<Pair<Long, T>>, render: (T) -> String) {
            if (rows.isEmpty()) return
            line(s(headingId), headingPaint)
            rows.forEach { (day, value) -> line("${date(day)}    ${render(value)}", bodyPaint, 3f) }
            gap()
        }
        fun days(n: Int): String = context.resources.getQuantityString(R.plurals.insights_days, n, n)
        table(R.string.export_table_cycles, content.cycleRows) { days(it) }
        table(
            if (content.maskingActive) R.string.export_table_durations_masked else R.string.export_table_durations,
            content.durationRows,
        ) { days(it) }
        table(R.string.export_table_flow, content.flowPeakRows) { flowName(it) }
        table(R.string.export_table_pbac, content.pbacRows.map { it.startEpochDay to it }) {
            (if (it.isLowerBound) s(R.string.insights_hmb_at_least) else "") + it.score
        }

        // ── Footer ─────────────────────────────────────────────────────────
        try {
            line(s(R.string.export_footer_device), smallPaint, 2f)
            line(s(R.string.export_footer_unencrypted), smallPaint)
            doc.finishPage(page)
            doc.writeTo(out)
        } finally {
            doc.close() // never leak the native document, even when the stream write throws
        }
    }

    private fun flowName(intensity: FlowIntensity): String = context.getString(
        when (intensity) {
            FlowIntensity.SPOTTING -> R.string.flow_spotting
            FlowIntensity.LIGHT -> R.string.flow_light
            FlowIntensity.MEDIUM -> R.string.flow_medium
            FlowIntensity.HEAVY -> R.string.flow_heavy
            FlowIntensity.FLOODING -> R.string.flow_flooding
        },
    )

    private companion object {
        // A4 in PostScript points.
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val MARGIN = 40f
        const val LINE_SPACING = 3f
    }
}
