package com.hxxp.sable.ui.tracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption

/**
 * The daily-tracker logging surface (Tasks 2–4): quick, low-friction tap-logging of today's mood,
 * discharge, sex drive, symptoms, digestion, stool, sexual activity, tests, life events, and physical
 * activity. Grouped under three headers that map to the three trackers. Designed to sit INSIDE the
 * Today screen's scrolling column (it lays out a plain Column — no scroll of its own).
 *
 * The options in each category are laid out as a uniform grid of small square buttons — up to 5 per row
 * (Task 5) — so the surface reads as one tidy, evenly-sized set. The column count (see [gridColumns]) is
 * width- AND font-scale-aware, so a button is never smaller than the 48dp touch target and a label never
 * truncates (fewer, bigger squares on narrow screens or at large text).
 *
 * The first group has six categories and most of the options, so its categories are one line each: the title,
 * what is logged, and a square + that opens the options in a dialog ([TrackerGroup.optionsInDialog]).
 *
 * Accessibility (UX-UI-GUIDE.md §2): group + category titles are TalkBack headings; each button is a
 * ≥48dp selectable that announces its label + selected state. All colour comes from theme roles (no raw
 * hex). These are LOGS, never a diagnosis (guardrail #5) — no flag or interpretation is shown here. The one
 * exception is an emergency pill: when to test and when to get help has to be seen by everyone who logs one.
 */
@Composable
fun TrackerLog(
    modifier: Modifier = Modifier,
    viewModel: TrackerViewModel = viewModel(factory = TrackerViewModel.Factory),
) {
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    TrackerLogContent(selected = selected, onToggle = viewModel::onToggle, modifier = modifier)
}

// internal (not private) so TrackerLogTest can render it with a plain selection set (no ViewModel).
@Composable
internal fun TrackerLogContent(
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    modifier: Modifier = Modifier,
    // The "How today went" heading; the calendar's day sheet turns it off and names the day itself.
    showTodayIntro: Boolean = true,
    // Off for a day so long ago that advice about an emergency pill no longer applies.
    showEmergencyPillAdvice: Boolean = true,
) {
    // One measured pass fixes the grid width for every category, so all rows share one column count.
    BoxWithConstraints(modifier = modifier) {
        val columns = gridColumns(availableWidth = maxWidth, fontScale = LocalDensity.current.fontScale)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (showTodayIntro) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.tracker_today_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.tracker_today_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            TrackerGroup.entries.forEach { group ->
                TrackerGroupSection(group, columns, selected, onToggle, showEmergencyPillAdvice)
            }
        }
    }
}

@Composable
private fun TrackerGroupSection(
    group: TrackerGroup,
    columns: Int,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    showEmergencyPillAdvice: Boolean,
) {
    val gap = if (group.optionsInDialog) TRACKER_GRID_GAP else 16.dp
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Text(
            text = stringResource(group.titleRes),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        group.categories.forEach { category ->
            if (group.optionsInDialog) {
                TrackerCategoryRow(category, selected, onToggle)
            } else {
                TrackerCategorySection(category, columns, selected, onToggle)
            }
            if (showEmergencyPillAdvice && category == TrackerOption.ACTIVITY_EMERGENCY_PILL.category &&
                TrackerOption.ACTIVITY_EMERGENCY_PILL in selected
            ) {
                Text(
                    text = stringResource(R.string.emergency_pill_advice_short),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun TrackerCategorySection(
    category: TrackerCategory,
    columns: Int,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(trackerCategoryTitleRes(category)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // A TalkBack heading so users can jump between the 11 categories, not just the 3 groups.
            modifier = Modifier.semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(TRACKER_GRID_GAP)) {
            TrackerOption.forCategory(category).chunked(columns).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(TRACKER_GRID_GAP),
                ) {
                    rowOptions.forEach { option ->
                        TrackerGridButton(
                            label = stringResource(trackerOptionLabelRes(option)),
                            isSelected = option in selected,
                            onClick = { onToggle(option) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Pad the final row so every button keeps the same 1/N width (stays uniform + square).
                    repeat(columns - rowOptions.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One line per category: its title, what is logged under it, and the + that opens its options. */
@Composable
private fun TrackerCategoryRow(
    category: TrackerCategory,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
) {
    var showOptions by rememberSaveable(category) { mutableStateOf(false) }
    val title = stringResource(trackerCategoryTitleRes(category))
    val logged = TrackerOption.forCategory(category).filter { it in selected }
        .map { stringResource(trackerOptionLabelRes(it)) }
        .joinToString(", ")
    // Spoken with its category: several of them share a bare "None" or "Low".
    val loggedSpoken = stringResource(R.string.sheet_tracker_category_line, title, logged)
    val cs = MaterialTheme.colorScheme

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            if (logged.isNotEmpty()) {
                Text(
                    text = logged,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { contentDescription = loggedSpoken },
                )
            }
        }
        Surface(
            onClick = { showOptions = true },
            shape = RoundedCornerShape(TRACKER_BUTTON_CORNER),
            color = cs.surfaceContainerHighest,
            contentColor = cs.onSurfaceVariant,
            border = BorderStroke(TRACKER_BUTTON_BORDER, cs.outlineVariant),
            modifier = Modifier.size(TRACKER_BUTTON_MIN_SIZE).semantics {
                role = Role.Button
                // Focus returns here when the options close, so this confirms what was picked.
                if (logged.isNotEmpty()) stateDescription = logged
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.tracker_add_a11y, title),
                )
            }
        }
    }

    if (showOptions) {
        TrackerOptionsDialog(
            title = title,
            category = category,
            selected = selected,
            onToggle = {
                onToggle(it)
                // Only one can apply, so picking it is the whole job.
                if (category.singleSelect) showOptions = false
            },
            onDismiss = { showOptions = false },
        )
    }
}

/**
 * All options of one category. Every tap is saved at once, as on the rest of this surface, so closing it any
 * way loses nothing. The window keeps the app's screenshot protection (Part E), as in `InfoDialog`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackerOptionsDialog(
    title: String,
    category: TrackerCategory,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
        title = { Text(text = title, modifier = Modifier.semantics { heading() }) },
        text = {
            // Chips as wide as their words: squares this narrow would break long ones in two.
            FlowRow(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .then(if (category.singleSelect) Modifier.selectableGroup() else Modifier),
                horizontalArrangement = Arrangement.spacedBy(TRACKER_GRID_GAP),
                verticalArrangement = Arrangement.spacedBy(TRACKER_GRID_GAP),
            ) {
                TrackerOption.forCategory(category).forEach { option ->
                    val isSelected = option in selected
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggle(option) },
                        label = { Text(stringResource(trackerOptionLabelRes(option))) },
                        // Always an icon, so no chip changes width and moves the others under a tapping finger.
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Filled.Check else Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize),
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = TRACKER_BUTTON_MIN_SIZE)
                            .semantics { if (category.singleSelect) role = Role.RadioButton },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.tracker_options_done))
            }
        },
    )
}

/**
 * One small square tracker button. Selected = filled `primaryContainer`; unselected = a subtle filled
 * cell with an outline. A selectable [Surface] so TalkBack announces the label + selected/not-selected
 * state (its fill/outline is the visual confirmation — no snackbar per tap). Colours are theme roles.
 */
@Composable
private fun TrackerGridButton(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        selected = isSelected,
        onClick = onClick,
        shape = RoundedCornerShape(TRACKER_BUTTON_CORNER),
        color = if (isSelected) cs.primaryContainer else cs.surfaceContainerHighest,
        contentColor = if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant,
        border = if (isSelected) null else BorderStroke(TRACKER_BUTTON_BORDER, cs.outlineVariant),
        // heightIn is OUTER so it actually enforces the ≥48dp floor; the width floor is guaranteed by
        // [gridColumns] capping the column count, so aspectRatio(1f) stays a real square in practice.
        modifier = modifier
            .heightIn(min = TRACKER_BUTTON_MIN_SIZE)
            .aspectRatio(1f),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(TRACKER_BUTTON_PADDING)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = TRACKER_BUTTON_FONT,
                lineHeight = TRACKER_BUTTON_LINE_HEIGHT,
                textAlign = TextAlign.Center,
                maxLines = 3,
            )
        }
    }
}

/**
 * Grid width (Task 5): up to 5 square buttons per row, but never so many that a cell would fall below the
 * 48dp touch target — and fewer (bigger) squares as the accessibility font scale grows, so labels never
 * truncate. Width-aware so an enlarged Display-size (density) setting, which narrows the effective width
 * WITHOUT changing fontScale, still keeps cells ≥48dp. Pure UI-layout logic, not clinical.
 */
private fun gridColumns(availableWidth: Dp, fontScale: Float): Int {
    val preferred = when {
        fontScale <= 1.15f -> 5
        fontScale <= 1.5f -> 4
        else -> 3
    }
    // Most columns whose cells stay ≥ 48dp: N·48 + (N−1)·gap ≤ width  ⇒  N ≤ (width+gap)/(48+gap).
    val widthMax = ((availableWidth + TRACKER_GRID_GAP) / (TRACKER_BUTTON_MIN_SIZE + TRACKER_GRID_GAP))
        .toInt().coerceAtLeast(1)
    return minOf(preferred, widthMax)
}

// Grid geometry (Task 5). UI-layout constants, not clinical values.
private val TRACKER_GRID_GAP = 8.dp
private val TRACKER_BUTTON_MIN_SIZE = 48.dp // the accessibility touch-target floor
private val TRACKER_BUTTON_CORNER = 12.dp
private val TRACKER_BUTTON_BORDER = 1.dp
private val TRACKER_BUTTON_PADDING = 3.dp
// Small type so multi-word labels ("Breast tenderness") wrap to ≤3 lines inside the square, no truncation.
private val TRACKER_BUTTON_FONT = 10.sp
private val TRACKER_BUTTON_LINE_HEIGHT = 12.sp
