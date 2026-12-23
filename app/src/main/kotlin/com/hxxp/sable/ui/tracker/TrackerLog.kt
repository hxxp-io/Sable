package com.hxxp.sable.ui.tracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import kotlin.math.roundToInt

/**
 * The daily-tracker logging surface (Tasks 2–4): quick, low-friction tap-logging of today's mood,
 * discharge, sex drive, symptoms, digestion, stool, sexual activity, tests, life events, and physical
 * activity. Grouped under three headers that map to the three trackers. Designed to sit INSIDE the
 * Today screen's scrolling column (it lays out a plain Column — no scroll of its own).
 *
 * Every category is one line, to keep Today short: its title, what is logged, and a square + that opens its
 * options in a dialog.
 *
 * Accessibility (UX-UI-GUIDE.md §2): group + category titles are TalkBack headings; each option is a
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
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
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
            TrackerGroupSection(group, selected, onToggle, showEmergencyPillAdvice)
        }
    }
}

@Composable
private fun TrackerGroupSection(
    group: TrackerGroup,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    showEmergencyPillAdvice: Boolean,
) {
    val emergencyPill = TrackerOption.ACTIVITY_EMERGENCY_PILL
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TRACKER_GAP)) {
        Text(
            text = stringResource(group.titleRes),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        group.categories.forEach { category ->
            val showAdvice = showEmergencyPillAdvice && category == emergencyPill.category && emergencyPill in selected
            TrackerCategoryRow(category, selected, onToggle, showAdvice)
            if (showAdvice) EmergencyPillAdvice()
        }
    }
}

@Composable
private fun EmergencyPillAdvice(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.emergency_pill_advice_short),
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}

/** One line per category: its title, what is logged under it, and the + that opens its options. */
@Composable
private fun TrackerCategoryRow(
    category: TrackerCategory,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    showEmergencyPillAdvice: Boolean,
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
            showEmergencyPillAdvice = showEmergencyPillAdvice,
            onDismiss = { showOptions = false },
        )
    }
}

/**
 * All options of one category. Every tap is saved at once, as on the rest of this surface, so closing it any
 * way loses nothing. Advice about an emergency pill shows here too, where it is logged. The window keeps the
 * app's screenshot protection (Part E), as in `InfoDialog`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackerOptionsDialog(
    title: String,
    category: TrackerCategory,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    showEmergencyPillAdvice: Boolean,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    var adviceTop by remember { mutableStateOf<Int?>(null) }
    var adviceSeen by remember { mutableStateOf(showEmergencyPillAdvice) }
    // The pill is the last option, so at large text sizes its advice would appear below what is in view.
    // Not when the options are reopened: then the first ones should be in view.
    LaunchedEffect(showEmergencyPillAdvice, adviceTop) {
        if (!showEmergencyPillAdvice) {
            adviceSeen = false
        } else if (!adviceSeen) {
            adviceTop?.let {
                scroll.animateScrollTo(it)
                adviceSeen = true
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
        title = { Text(text = title, modifier = Modifier.semantics { heading() }) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Chips are as wide as their words, so none breaks in two.
                FlowRow(
                    modifier = if (category.singleSelect) Modifier.selectableGroup() else Modifier,
                    horizontalArrangement = Arrangement.spacedBy(TRACKER_GAP),
                    verticalArrangement = Arrangement.spacedBy(TRACKER_GAP),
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
                if (showEmergencyPillAdvice) {
                    EmergencyPillAdvice(
                        Modifier
                            .onPlaced { adviceTop = it.positionInParent().y.roundToInt() }
                            // Only here: the pill is logged here, and two copies would be read out twice.
                            .semantics { liveRegion = LiveRegionMode.Polite },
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

// UI-layout constants, not clinical values.
private val TRACKER_GAP = 8.dp
private val TRACKER_BUTTON_MIN_SIZE = 48.dp // the accessibility touch-target floor
private val TRACKER_BUTTON_CORNER = 12.dp
private val TRACKER_BUTTON_BORDER = 1.dp
