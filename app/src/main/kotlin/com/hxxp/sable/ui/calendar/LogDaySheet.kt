package com.hxxp.sable.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.hxxp.sable.R
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.ProductType
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.UpdatePeriodResult
import com.hxxp.sable.ui.common.FlowColorSection
import com.hxxp.sable.ui.common.FlowIntensitySelector
import com.hxxp.sable.ui.common.FlowTextureSection
import com.hxxp.sable.ui.tracker.TrackerGroup
import com.hxxp.sable.ui.tracker.TrackerLogContent
import com.hxxp.sable.ui.tracker.trackerCategoryTitleRes
import com.hxxp.sable.ui.tracker.trackerOptionLabelRes
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Bottom sheet to log/edit a single calendar day (opened by tapping a past-or-today cell). Progressive
 * disclosure (UX-UI-GUIDE.md §3): the common actions (mark start, set flow) are front-and-centre; the
 * "ended this day" action appears only when there is an open period it can close, and asks first if
 * ending there would remove flow logged on later days of that period. All actions are ≥48dp; colours
 * from theme roles.
 *
 * On a day that belongs to a logged period, the sheet names that period's dates and offers "Edit
 * period dates" ([EditPeriodDatesDialog]); "Bleeding started this day" is NOT offered there, because a
 * second start inside one bleed would split it into a fake short cycle (the repository refuses it too).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDaySheet(
    detail: DayDetail,
    onDismiss: () -> Unit,
    onStartPeriod: (Long) -> Unit,
    onRemovePeriodStart: (Long) -> Unit,
    onEndPeriod: (periodId: Long, epochDay: Long) -> Unit,
    onSetFlow: (Long, FlowIntensity) -> Unit,
    onClearFlow: (Long) -> Unit,
    onSetFlowDetail: (epochDay: Long, clotSize: ClotSize?, productType: ProductType?, productCount: Int?, floodingCount: Int?) -> Unit,
    onEditPeriodDates: suspend (periodId: Long, startEpochDay: Long, endEpochDay: Long?) -> UpdatePeriodResult,
    onToggleTracker: (Long, TrackerOption) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingPeriodId by rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    var moveRefusal by rememberSaveable(detail.epochDay) { mutableStateOf<String?>(null) }
    var confirmingEnd by rememberSaveable(detail.epochDay) { mutableStateOf(false) }
    // If an edit moved this day out of the period being edited, the dialog left composition without
    // closing; forget it, so it can't pop back up if the day later belongs to that period again.
    LaunchedEffect(detail.period?.id) {
        if (detail.period?.id != editingPeriodId) editingPeriodId = null
    }
    val dateLabel = remember(detail.epochDay) {
        LocalDate.ofEpochDay(detail.epochDay)
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // With skipPartiallyExpanded the sheet's Expanded anchor clamps at offset 0, so any
                // content taller than the window was simply CLIPPED with no way to reach it. Expanding
                // the optional PBAC detail stacks title + start/end buttons + two chip blocks + two
                // steppers + clot controls, which overflows a normal phone at default font size and
                // certainly does at large type - taking the Close button with it.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.sheet_title, dateLabel),
                style = MaterialTheme.typography.titleLarge,
            )

            if (detail.isPeriodStart) {
                OutlinedButton(
                    onClick = { onRemovePeriodStart(detail.epochDay) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_start_remove))
                }
            } else if (detail.movablePeriod != null) {
                val movable = detail.movablePeriod
                Text(
                    text = stringResource(R.string.sheet_period_move_start_why, formatMedium(movable.startEpochDay)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        // Bounds were checked when the sheet was built; the repository re-validates,
                        // and any refusal or error is shown rather than swallowed.
                        scope.launch {
                            moveRefusal = runPeriodEdit {
                                onEditPeriodDates(movable.id, detail.epochDay, movable.endEpochDay)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_move_start))
                }
                moveRefusal?.let { code ->
                    Text(
                        text = refusalMessage(code),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            } else if (detail.period == null) {
                Button(
                    onClick = { onStartPeriod(detail.epochDay) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_start_add))
                }
            }

            // Driven by endablePeriod (not just its id) so the count below is always known: the
            // button never appears in a state where it could remove flow without saying so first.
            detail.endablePeriod?.let { endable ->
                // Ending here gives up any later days the calendar paints for this period; flow logged
                // on them is removed with the end, so say so and ask first. With nothing to remove it
                // stays one tap.
                val flowDaysCleared = endable.flowDaysClearedBy(endable.startEpochDay, detail.epochDay)
                LaunchedEffect(flowDaysCleared) { if (flowDaysCleared == 0) confirmingEnd = false }
                OutlinedButton(
                    onClick = {
                        if (flowDaysCleared > 0) confirmingEnd = true
                        else onEndPeriod(endable.id, detail.epochDay)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_end_here))
                }
                if (confirmingEnd && flowDaysCleared > 0) {
                    AlertDialog(
                        onDismissRequest = { confirmingEnd = false },
                        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
                        title = { Text(stringResource(R.string.sheet_end_confirm_title, formatMedium(detail.epochDay))) },
                        text = {
                            // Scrolls so it can't clip at very large text (the slot is height-limited).
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text(pluralStringResource(R.plurals.sheet_end_confirm_flow, flowDaysCleared, flowDaysCleared))
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmingEnd = false
                                onEndPeriod(endable.id, detail.epochDay)
                            }) { Text(stringResource(R.string.sheet_end_confirm_ok)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmingEnd = false }) {
                                Text(stringResource(R.string.edit_period_cancel))
                            }
                        },
                    )
                }
            }

            detail.period?.let { period ->
                Text(
                    text = periodSummary(period),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Polite live region: after an edit or a move, TalkBack hears the new dates.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                OutlinedButton(
                    onClick = { editingPeriodId = period.id },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_edit))
                }
                if (editingPeriodId == period.id) {
                    EditPeriodDatesDialog(
                        period = period,
                        onDismiss = { editingPeriodId = null },
                        onSave = { start, end -> onEditPeriodDates(period.id, start, end) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.sheet_flow_label),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowIntensitySelector(
                selected = detail.flow,
                onSelect = { onSetFlow(detail.epochDay, it) },
                onClear = { onClearFlow(detail.epochDay) },
            )

            // Optional PBAC-style detail (decision A): only offered once a flow intensity exists (detail
            // can't exist without one), behind a single toggle — never required, never nagged about.
            if (detail.flow != null) {
                FlowDetailSection(detail = detail, onSetFlowDetail = onSetFlowDetail)
            }

            DayTrackerSection(detail = detail, onToggleTracker = onToggleTracker)

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.sheet_close))
            }
        }
    }
}

/**
 * What was logged for this day beyond bleeding: symptoms, moods, tests, events and flow appearance. Shown
 * as a plain list first (looking back is the common reason to open an old day), with the same choices as
 * Today one tap away to add something missed or fix a slip.
 */
@Composable
private fun DayTrackerSection(detail: DayDetail, onToggleTracker: (Long, TrackerOption) -> Unit) {
    var expanded by rememberSaveable(detail.epochDay) { mutableStateOf(false) }
    val toggleState = stringResource(
        if (expanded) R.string.insights_state_expanded else R.string.insights_state_collapsed,
    )

    Text(
        text = stringResource(R.string.sheet_tracker_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
    if (detail.trackerSelections.isEmpty()) {
        Text(
            text = stringResource(R.string.sheet_tracker_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        // Grouped by category, because a bare "Low" or "High" says nothing without "Sex drive" beside it.
        // Once the choices are open, the rows of [TrackerGroup.STATUS] list their own entries.
        TrackerCategory.entries.filterNot { expanded && it in TrackerGroup.STATUS.categories }.forEach { category ->
            val logged = TrackerOption.forCategory(category).filter { it in detail.trackerSelections }
            if (logged.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.sheet_tracker_category_line,
                        stringResource(trackerCategoryTitleRes(category)),
                        logged.map { stringResource(trackerOptionLabelRes(it)) }.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    OutlinedButton(
        onClick = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { stateDescription = toggleState },
    ) {
        Text(
            stringResource(
                when {
                    expanded -> R.string.sheet_tracker_hide
                    detail.trackerSelections.isEmpty() -> R.string.sheet_tracker_add
                    else -> R.string.sheet_tracker_change
                },
            ),
        )
    }
    if (expanded) {
        FlowColorSection(selected = detail.trackerSelections, onToggle = { onToggleTracker(detail.epochDay, it) })
        FlowTextureSection(selected = detail.trackerSelections, onToggle = { onToggleTracker(detail.epochDay, it) })
        TrackerLogContent(
            selected = detail.trackerSelections,
            onToggle = { onToggleTracker(detail.epochDay, it) },
            showTodayIntro = false,
            showEmergencyPillAdvice = LocalDate.now().toEpochDay() - detail.epochDay <= ClinicalConstants.EMERGENCY_PILL_ADVICE_DAYS,
        )
    }
}

/**
 * The optional PBAC-style detail (product / counts / clots), collapsed by default. Every change writes
 * the FULL current detail set through one callback, so a single field edit can never clobber the others.
 * All chips/buttons ≥48dp; steppers announce their action + target; theme roles only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowDetailSection(
    detail: DayDetail,
    onSetFlowDetail: (Long, ClotSize?, ProductType?, Int?, Int?) -> Unit,
) {
    var expanded by rememberSaveable(detail.epochDay) {
        // Auto-open when detail already exists: the user came back to edit, not to re-discover the toggle.
        mutableStateOf(
            detail.clotSize != null || detail.productType != null ||
                detail.productCount != null || detail.floodingCount != null,
        )
    }
    val toggleState = stringResource(
        if (expanded) R.string.insights_state_expanded else R.string.insights_state_collapsed,
    )
    TextButton(
        onClick = { expanded = !expanded },
        modifier = Modifier.semantics { stateDescription = toggleState },
    ) {
        Text(stringResource(if (expanded) R.string.sheet_detail_hide else R.string.sheet_detail_toggle))
    }
    if (!expanded) return

    // Local draft, source of truth while the sheet is open: writing through the StateFlow snapshot
    // would let taps faster than the DB round-trip clobber each other (a `+`,`+` yielding 1). The draft
    // updates instantly, every change persists the FULL set, and a reopen re-seeds from the DB.
    var clot by remember(detail.epochDay) { mutableStateOf(detail.clotSize) }
    var product by remember(detail.epochDay) { mutableStateOf(detail.productType) }
    var products by remember(detail.epochDay) { mutableStateOf(detail.productCount) }
    var flooding by remember(detail.epochDay) { mutableStateOf(detail.floodingCount) }

    fun write() = onSetFlowDetail(detail.epochDay, clot, product, products, flooding)

    Text(
        text = stringResource(R.string.sheet_detail_why),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Text(text = stringResource(R.string.sheet_product_label), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProductType.entries.forEach { option ->
            val selected = product == option
            FilterChip(
                selected = selected,
                onClick = { product = if (selected) null else option; write() }, // tap-again clears
                label = { Text(productLabel(option)) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }

    CountStepper(
        label = stringResource(R.string.sheet_products_used),
        count = products,
        onCount = { products = it; write() },
    )
    CountStepper(
        label = stringResource(R.string.sheet_flooding_count),
        count = flooding,
        onCount = { flooding = it; write() },
    )

    Text(text = stringResource(R.string.sheet_clots_label), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ClotSize.entries.forEach { option ->
            val selected = clot == option
            FilterChip(
                selected = selected,
                onClick = { clot = if (selected) null else option; write() },
                label = { Text(clotLabel(option)) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/**
 * A −/value/+ row. Null shows as 0 ("not recorded"); the first + writes 1, and decrementing back to
 * zero stores NULL again — the display can't distinguish 0 from not-recorded, so persisting the
 * distinction would silently pin the expander open forever. Buttons ≥48dp; the value node carries its
 * label + a polite live region so TalkBack never announces a bare, orphaned number.
 */
@Composable
private fun CountStepper(label: String, count: Int?, onCount: (Int?) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        val current = count ?: 0
        IconButton(
            onClick = { if (current > 0) onCount((current - 1).takeIf { it > 0 }) },
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.sheet_count_decrease, label),
            )
        }
        val valueDescription = "$label: $current"
        Text(
            text = current.toString(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics {
                contentDescription = valueDescription
                liveRegion = LiveRegionMode.Polite
            },
        )
        IconButton(
            onClick = { if (current < MAX_DETAIL_COUNT) onCount(current + 1) },
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(R.string.sheet_count_increase, label),
            )
        }
    }
}

@Composable
private fun productLabel(product: ProductType): String = stringResource(
    when (product) {
        ProductType.PAD -> R.string.product_pad
        ProductType.TAMPON -> R.string.product_tampon
        ProductType.CUP -> R.string.product_cup
        ProductType.PERIOD_UNDERWEAR -> R.string.product_underwear
        ProductType.DISC -> R.string.product_disc
        ProductType.OTHER -> R.string.product_other
    },
)

@Composable
private fun clotLabel(clot: ClotSize): String = stringResource(
    when (clot) {
        ClotSize.NONE -> R.string.clot_none
        ClotSize.SMALL -> R.string.clot_small
        ClotSize.LARGE -> R.string.clot_large
    },
)

/** "This period: 3 Dec 2026 to 7 Dec 2026", or "…from 3 Dec 2026, no end date yet" while it is open. */
@Composable
private fun periodSummary(period: PeriodOnDay): String {
    val start = formatMedium(period.startEpochDay)
    return period.endEpochDay?.let { end ->
        stringResource(R.string.sheet_period_summary_closed, start, formatMedium(end))
    } ?: stringResource(R.string.sheet_period_summary_open, start)
}

@Composable
private fun formatMedium(epochDay: Long): String = remember(epochDay) {
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}

/** Sanity ceiling on the steppers (layout guard, not a clinical value — nothing clinical caps counts). */
private const val MAX_DETAIL_COUNT = 30
