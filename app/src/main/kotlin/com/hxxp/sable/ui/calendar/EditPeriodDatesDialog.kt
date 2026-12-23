package com.hxxp.sable.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.hxxp.sable.R
import com.hxxp.sable.data.repository.UpdatePeriodResult
import com.hxxp.sable.domain.cycle.CycleCalculations
import com.hxxp.sable.domain.cycle.PeriodDateRules
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Days ↔ the UTC-midnight millis Material's DatePicker speaks. Epoch-days are zone-free, so is this. */
private const val MILLIS_PER_DAY = 86_400_000L
internal fun Long.epochDayToUtcMillis(): Long = this * MILLIS_PER_DAY
internal fun Long.utcMillisToEpochDay(): Long = Math.floorDiv(this, MILLIS_PER_DAY)

private enum class PickerTarget { START, END }

/**
 * Change a logged period's start and end dates (UX-UI-GUIDE §1: editing a past cycle is a deeper,
 * progressively-disclosed flow — calendar → day → "Edit period dates").
 *
 * Every date the pickers offer comes from [PeriodOnDay.bounds] — the same [PeriodDateRules] the
 * repository enforces — so impossible days (the future, days of a neighbouring period) are greyed out
 * rather than refused after the fact. The repository still re-validates (the source of truth); if it
 * refuses (e.g. another screen changed the data meanwhile) the reason is shown and nothing is written.
 *
 * Accessibility: date buttons and the "still going" row are ≥48dp; each date button announces its
 * label AND current value; the error line is a polite live region; colours are theme roles only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPeriodDatesDialog(
    period: PeriodOnDay,
    onDismiss: () -> Unit,
    onSave: suspend (startEpochDay: Long, endEpochDay: Long?) -> UpdatePeriodResult,
) {
    val bounds = period.bounds
    var start by rememberSaveable(period.id) { mutableLongStateOf(period.startEpochDay) }
    // An un-ended period's default end is the last day the calendar paints for it (the same stale
    // bound), so saving after changing only the start doesn't silently shrink it to a 1-day bleed.
    var end by rememberSaveable(period.id) {
        mutableLongStateOf(
            period.endEpochDay ?: (
                CycleCalculations.coverageEndEpochDay(
                    startEpochDay = period.startEpochDay,
                    endEpochDay = null,
                    nextPeriodStartEpochDay = null, // already folded into latestDayEpochDay
                    todayEpochDay = bounds.latestDayEpochDay,
                ) ?: period.startEpochDay
                ),
        )
    }
    var ongoing by rememberSaveable(period.id) { mutableStateOf(period.endEpochDay == null && bounds.mayBeOngoing) }
    var picker by rememberSaveable(period.id) { mutableStateOf<PickerTarget?>(null) }
    var refusal by rememberSaveable(period.id) { mutableStateOf<String?>(null) } // a Verdict name or NOT_FOUND
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The end never shows earlier than the start (the pickers prevent it; this is belt-and-braces,
    // derived rather than written back during composition).
    val shownEnd = maxOf(end, start)
    val endOrNull: Long? = if (ongoing) null else shownEnd

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        // Explicit, for the audit trail: dialogs are separate windows, and must inherit MainActivity's
        // FLAG_SECURE (it is also the default).
        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
        title = { Text(stringResource(R.string.edit_period_title)) },
        text = {
            val scroll = rememberScrollState()
            // The refusal sits at the top; bring it into view if the user had scrolled down to Save.
            LaunchedEffect(refusal) { if (refusal != null) scroll.animateScrollTo(0) }
            Column(
                modifier = Modifier.verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // First, so it is on screen at large text sizes (TalkBack hears it via the live region).
                refusal?.let { code ->
                    val message = refusalMessage(code)
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                DateRow(
                    label = stringResource(R.string.edit_period_started),
                    value = formatDay(start),
                    enabled = true,
                    onClick = { picker = PickerTarget.START },
                )
                DateRow(
                    label = stringResource(R.string.edit_period_ended),
                    value = if (ongoing) stringResource(R.string.edit_period_still_going) else formatDay(shownEnd),
                    enabled = !ongoing,
                    onClick = { picker = PickerTarget.END },
                )
                // Said BEFORE saving, because saving deletes it: flow logged on days these dates give up.
                // Right under the dates the user just changed, so it is on screen at large text sizes
                // too (the scrolling body can otherwise push it below an always-visible Save).
                val flowDaysCleared = remember(period, start, endOrNull) { period.flowDaysClearedBy(start, endOrNull) }
                if (flowDaysCleared > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.edit_period_flow_cleared, flowDaysCleared, flowDaysCleared),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (bounds.mayBeOngoing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = ongoing, role = Role.Checkbox, onValueChange = {
                                ongoing = it
                                refusal = null
                            }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = ongoing, onCheckedChange = null)
                        Text(
                            text = stringResource(R.string.edit_period_still_going_toggle),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                Text(
                    text = if (ongoing) {
                        stringResource(R.string.edit_period_summary_ongoing)
                    } else {
                        val days = (shownEnd - start + 1).toInt()
                        pluralStringResource(R.plurals.edit_period_summary_days, days, days)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.edit_period_recalc_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        // The write itself runs in the ViewModel's scope (see CalendarViewModel), so it
                        // completes even if this dialog leaves composition first; only the reaction
                        // below is tied to the dialog.
                        val code = try {
                            runPeriodEdit { onSave(start, endOrNull) }
                        } finally {
                            saving = false
                        }
                        if (code == null) onDismiss() else refusal = code
                    }
                },
            ) { Text(stringResource(R.string.edit_period_save)) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.edit_period_cancel)) }
        },
    )

    when (picker) {
        PickerTarget.START -> DayPicker(
            initial = start,
            // A start can't be after the chosen end, nor outside the neighbours/today.
            earliest = bounds.earliestStartEpochDay,
            latest = if (ongoing) bounds.latestDayEpochDay else minOf(shownEnd, bounds.latestDayEpochDay),
            current = period.startEpochDay,
            onPicked = { start = it; refusal = null; picker = null },
            onDismiss = { picker = null },
        )
        PickerTarget.END -> DayPicker(
            initial = shownEnd,
            earliest = start,
            latest = bounds.latestDayEpochDay,
            current = period.endEpochDay,
            onPicked = { end = it; refusal = null; picker = null },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

internal const val REFUSAL_NOT_FOUND = "NOT_FOUND"
internal const val REFUSAL_FAILED = "FAILED"

/** Maps a save outcome to the refusal code shown to the user, or null when it saved. */
internal fun UpdatePeriodResult?.refusalCode(): String? = when (this) {
    UpdatePeriodResult.Updated -> null
    UpdatePeriodResult.NotFound -> REFUSAL_NOT_FOUND
    is UpdatePeriodResult.Rejected -> verdict.name
    null -> REFUSAL_FAILED
}

/**
 * Run a date edit and never fail silently or crash: a refusal, a vanished period, or an exception all
 * come back as a code for [refusalMessage]; cancellation still propagates.
 */
internal suspend fun runPeriodEdit(edit: suspend () -> UpdatePeriodResult): String? {
    val result = try {
        edit()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    return result.refusalCode()
}

@Composable
internal fun refusalMessage(code: String): String = stringResource(
    when (code) {
        PeriodDateRules.Verdict.IN_FUTURE.name -> R.string.edit_period_error_future
        PeriodDateRules.Verdict.END_BEFORE_START.name -> R.string.edit_period_error_end_before_start
        PeriodDateRules.Verdict.OVERLAPS_PREVIOUS.name -> R.string.edit_period_error_overlaps_previous
        PeriodDateRules.Verdict.OVERLAPS_NEXT.name -> R.string.edit_period_error_overlaps_next
        PeriodDateRules.Verdict.MUST_HAVE_END.name -> R.string.edit_period_error_must_have_end
        REFUSAL_FAILED -> R.string.edit_period_error_failed
        else -> R.string.edit_period_error_not_found
    },
)

/**
 * A labelled date. When [enabled] it is a button that opens the picker (announced as "label: value.
 * Change date"); when not (the end of a period marked "still going") the value is plain readable text,
 * never faint disabled-button text, and is announced as one "label, value" node.
 */
@Composable
internal fun DateRow(label: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    if (!enabled) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically),
            )
        }
        return
    }
    val spoken = stringResource(R.string.edit_period_date_button_a11y, label, value)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The button's own description already says the label; don't announce it twice.
        Text(text = label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clearAndSetSemantics {})
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = spoken },
        ) {
            Text(value)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(
    initial: Long,
    earliest: Long?,
    latest: Long,
    current: Long?,
    onPicked: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectable = remember(earliest, latest, current) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                PeriodDateRules.isPickable(utcTimeMillis.utcMillisToEpochDay(), earliest, latest, current)

            override fun isSelectableYear(year: Int): Boolean {
                val latestYear = LocalDate.ofEpochDay(maxOf(latest, current ?: latest)).year
                val earliestYear = earliest?.let { LocalDate.ofEpochDay(minOf(it, current ?: it)).year }
                return year <= latestYear && (earliestYear == null || year >= earliestYear)
            }
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.epochDayToUtcMillis(),
        selectableDates = selectable,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPicked(it.utcMillisToEpochDay()) } },
            ) { Text(stringResource(R.string.edit_period_pick_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.edit_period_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

@Composable
internal fun formatDay(epochDay: Long): String = remember(epochDay) {
    // Built per call (not a top-level formatter) so a runtime locale change is honoured.
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}
