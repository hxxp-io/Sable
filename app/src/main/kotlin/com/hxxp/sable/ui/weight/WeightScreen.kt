package com.hxxp.sable.ui.weight

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.WeightUnit
import com.hxxp.sable.domain.weight.WeightPoint
import com.hxxp.sable.domain.weight.WeightSummary
import com.hxxp.sable.domain.weight.WeightTrend
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The weight screen (Task 5), shown full-screen over the main app. Log today's weight, see the current
 * value + a NEUTRAL trend (up/down/steady — never good/bad), a line chart over time, summary stats
 * (net change, recent average, entry count), and an editable history. Weight is sensitive: the tone is
 * plain and non-judgmental, the trend is never colored red-bad/green-good, and all-time "lowest/highest"
 * records are deliberately omitted as relapse anchors for the DE-risk audience (§B.0.1; WeightStats KDoc).
 *
 * FLAG_SECURE (set app-wide in MainActivity) covers this screen — the values are never captured in a
 * screenshot or recents thumbnail (Part E). All colour is from theme roles; targets are ≥48dp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightScreen(
    onExit: () -> Unit,
    viewModel: WeightViewModel = viewModel(factory = WeightViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<WeightPoint?>(null) }

    // System/gesture back returns to the main app (matches SettingsSection); without this the early
    // return in SableApp leaves back unhandled and the press would exit the app.
    BackHandler { onExit() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.weight_title)) },
                navigationIcon = {
                    IconButton(onClick = onExit) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                // enableEdgeToEdge() sets decorFitsSystemWindows=false, so the platform no longer
                // resizes the window for the keyboard - and targetSdk 36 (Android 16) removes the
                // opt-out, so this must be handled in Compose. Scaffold's default contentWindowInsets
                // is systemBars, NOT ime, so without this the soft keyboard covers the field being
                // typed into.
                //
                // ORDER: imePadding comes BEFORE verticalScroll so it shrinks the scroll VIEWPORT.
                // Applied after (i.e. inside the scroll container) it would merely pad the content,
                // leaving the viewport extending under the keyboard - so Compose's focus-driven
                // auto-scroll could still bring a field "into view" at a position the keyboard covers.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EntryCard(
                unit = state.unit,
                todayGrams = state.todayGrams,
                onSave = viewModel::onSaveTodayGrams,
                onSetUnit = viewModel::onSetUnit,
            )

            if (state.series.isEmpty()) {
                EmptyState()
            } else {
                HeadlineCard(summary = state.summary, unit = state.unit)
                ChartCard(series = state.series)
                StatsCard(summary = state.summary, unit = state.unit)
                HistoryCard(series = state.series, unit = state.unit, onDelete = { pendingDelete = it })
            }
        }
    }

    pendingDelete?.let { point ->
        val dateLabel = remember(point.epochDay) { formatDate(point.epochDay) }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.weight_delete_confirm_title)) },
            text = { Text(stringResource(R.string.weight_delete_confirm_body, dateLabel)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.onDeleteDate(point.epochDay)
                    pendingDelete = null
                }) { Text(stringResource(R.string.weight_delete_confirm_action)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun EntryCard(
    unit: WeightUnit,
    todayGrams: Int?,
    onSave: (Int) -> Unit,
    onSetUnit: (WeightUnit) -> Unit,
) {
    // Re-seed the field when the unit or today's stored value changes (so switching kg/lb reformats,
    // and a save reflects back). Local edits between those events are preserved.
    var input by rememberSaveable(unit, todayGrams) {
        mutableStateOf(todayGrams?.let { WeightFormat.value(it, unit) } ?: "")
    }
    var invalid by rememberSaveable(unit) { mutableStateOf(false) }
    val unitLabel = weightUnitLabel(unit)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.weight_add_title), style = MaterialTheme.typography.titleMedium)

            // Unit toggle (kg / lb).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightUnit.entries.forEach { u ->
                    FilterChip(
                        selected = u == unit,
                        onClick = { if (u != unit) onSetUnit(u) },
                        label = { Text(weightUnitLabel(u)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; invalid = false },
                    label = { Text(stringResource(R.string.weight_input_label, unitLabel)) },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val grams = WeightFormat.parseToGrams(input, unit)
                        if (grams == null) invalid = true else onSave(grams)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (todayGrams == null) R.string.weight_save else R.string.weight_update))
                }
            }
            if (invalid) {
                Text(
                    text = stringResource(
                        R.string.weight_invalid_range,
                        stringResource(R.string.weight_value, WeightFormat.value(WeightFormat.MIN_GRAMS, unit), unitLabel),
                        stringResource(R.string.weight_value, WeightFormat.value(WeightFormat.MAX_GRAMS, unit), unitLabel),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.weight_empty_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.weight_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeadlineCard(summary: WeightSummary, unit: WeightUnit) {
    val latest = summary.latest ?: return
    val unitLabel = weightUnitLabel(unit)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.weight_current_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = stringResource(R.string.weight_value, WeightFormat.value(latest.grams, unit), unitLabel),
                style = MaterialTheme.typography.headlineMedium,
            )
            TrendRow(summary.recentTrend, unit)
        }
    }
}

@Composable
private fun TrendRow(trend: WeightTrend?, unit: WeightUnit) {
    val text = weightTrendText(trend, unit)
    if (trend == null) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val (icon, descRes) = weightTrendIcon(trend.direction)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // NEUTRAL tint — direction is informational, not good/bad (§B.0.1).
        Icon(icon, contentDescription = stringResource(descRes), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChartCard(series: List<WeightPoint>) {
    val a11y = pluralStringResource(
        R.plurals.weight_chart_a11y,
        series.size,
        series.size,
        formatDate(series.first().epochDay),
        formatDate(series.last().epochDay),
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            WeightChart(points = series, a11yDescription = a11y)
        }
    }
}

@Composable
private fun StatsCard(summary: WeightSummary, unit: WeightUnit) {
    val unitLabel = weightUnitLabel(unit)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            summary.netChangeGrams?.let {
                StatRow(stringResource(R.string.weight_stat_net_change), formatSigned(it, unit, unitLabel))
            }
            summary.movingAverageGrams?.let {
                StatRow(
                    stringResource(R.string.weight_stat_average),
                    stringResource(R.string.weight_value, WeightFormat.averageValue(it, unit), unitLabel),
                )
            }
            // NOTE: all-time "Lowest"/"Highest" stats are deliberately NOT shown — they act as a
            // personal-record relapse anchor for the DE-risk audience (see WeightStats KDoc). The
            // chart's y-axis already conveys the range in-context. Do not re-add them here.
            StatRow(stringResource(R.string.weight_stat_entries), summary.entryCount.toString())
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HistoryCard(series: List<WeightPoint>, unit: WeightUnit, onDelete: (WeightPoint) -> Unit) {
    val unitLabel = weightUnitLabel(unit)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.weight_history_title), style = MaterialTheme.typography.titleMedium)
            // Newest first.
            series.asReversed().forEach { point ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(formatDate(point.epochDay), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.weight_value, WeightFormat.value(point.grams, unit), unitLabel),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { onDelete(point) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.weight_history_delete))
                    }
                }
            }
        }
    }
}

/** A signed change value using the neutral ± / + / − wrappers. */
@Composable
private fun formatSigned(deltaGrams: Int, unit: WeightUnit, unitLabel: String): String {
    val valueWithUnit = stringResource(R.string.weight_value, WeightFormat.magnitude(deltaGrams, unit), unitLabel)
    return when {
        deltaGrams > 0 -> stringResource(R.string.weight_signed_up, valueWithUnit)
        deltaGrams < 0 -> stringResource(R.string.weight_signed_down, valueWithUnit)
        else -> stringResource(R.string.weight_signed_zero, valueWithUnit)
    }
}

private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFormatter)
