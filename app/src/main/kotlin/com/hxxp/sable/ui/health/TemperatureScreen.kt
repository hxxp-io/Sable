package com.hxxp.sable.ui.health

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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.DataSource
import com.hxxp.sable.data.db.entity.TemperatureUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The Temperature (basal body temperature) screen (Task 6), full-screen from a Today card. Log today's
 * temperature manually (°C/°F), see the latest reading, the pattern over time, and an editable history
 * that shows whether each reading was typed or imported from Health Connect.
 *
 * HONESTY (§B.3): BBT can hint at ovulation but confirms it only after the fact — the screen states this
 * plainly and never frames temperature as a way to prevent pregnancy. FLAG_SECURE (app-wide) covers it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemperatureScreen(
    onExit: () -> Unit,
    viewModel: TemperatureViewModel = viewModel(factory = TemperatureViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<BbtLogEntity?>(null) }

    BackHandler { onExit() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.temp_title)) },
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
                todayEntry = state.todayEntry,
                onSave = viewModel::onSaveTodayMilliC,
                onSetUnit = viewModel::onSetUnit,
            )

            if (state.series.isEmpty()) {
                EmptyState()
            } else {
                state.birthControl?.takeIf { it.masksMenstruation }?.let { method ->
                    Text(
                        text = stringResource(
                            if (method.hasPackSchedule) R.string.temp_combined_method_note
                            else R.string.temp_hormonal_method_note,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HeadlineCard(series = state.series, unit = state.unit)
                ChartCard(series = state.series)
                HistoryCard(series = state.series, unit = state.unit, onDelete = { pendingDelete = it })
            }
        }
    }

    pendingDelete?.let { entry ->
        val dateLabel = remember(entry.date) { formatDate(entry.date) }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.temp_delete_confirm_title)) },
            text = { Text(stringResource(R.string.temp_delete_confirm_body, dateLabel)) },
            confirmButton = {
                TextButton(onClick = { viewModel.onDeleteDate(entry.date); pendingDelete = null }) {
                    Text(stringResource(R.string.temp_history_delete))
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun EntryCard(
    unit: TemperatureUnit,
    todayEntry: BbtLogEntity?,
    onSave: (Int) -> Unit,
    onSetUnit: (TemperatureUnit) -> Unit,
) {
    var input by rememberSaveable(unit, todayEntry?.tempMilliC) {
        mutableStateOf(todayEntry?.let { TemperatureFormat.value(it.tempMilliC, unit) } ?: "")
    }
    var invalid by rememberSaveable(unit) { mutableStateOf(false) }
    val unitLabel = temperatureUnitLabel(unit)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.temp_add_title), style = MaterialTheme.typography.titleMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TemperatureUnit.entries.forEach { u ->
                    FilterChip(
                        selected = u == unit,
                        onClick = { if (u != unit) onSetUnit(u) },
                        label = { Text(temperatureUnitLabel(u)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; invalid = false },
                    label = { Text(stringResource(R.string.temp_input_label, unitLabel)) },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val milliC = TemperatureFormat.parseToMilliC(input, unit)
                        if (milliC == null) invalid = true else onSave(milliC)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (todayEntry == null) R.string.temp_save else R.string.temp_update))
                }
            }
            if (invalid) {
                Text(
                    text = stringResource(
                        R.string.temp_invalid_range,
                        stringResource(R.string.temp_value, TemperatureFormat.value(TemperatureFormat.MIN_MILLI_C, unit), unitLabel),
                        stringResource(R.string.temp_value, TemperatureFormat.value(TemperatureFormat.MAX_MILLI_C, unit), unitLabel),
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
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.temp_empty_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.temp_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            EstimateNote()
        }
    }
}

@Composable
private fun HeadlineCard(series: List<BbtLogEntity>, unit: TemperatureUnit) {
    val latest = series.last()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.temp_current_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.temp_value, TemperatureFormat.value(latest.tempMilliC, unit), temperatureUnitLabel(unit)),
                style = MaterialTheme.typography.headlineMedium,
            )
            EstimateNote()
        }
    }
}

/** The required honesty note: BBT is an after-the-fact estimate, never contraception (§B.3). */
@Composable
private fun EstimateNote() {
    Text(
        text = stringResource(R.string.temp_estimate_note),
        style = MaterialTheme.typography.bodySmall,
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChartCard(series: List<BbtLogEntity>) {
    val a11y = pluralStringResource(
        R.plurals.temp_chart_a11y,
        series.size,
        series.size,
        formatDate(series.first().date),
        formatDate(series.last().date),
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) { TemperatureChart(series = series, a11yDescription = a11y) }
    }
}

@Composable
private fun HistoryCard(series: List<BbtLogEntity>, unit: TemperatureUnit, onDelete: (BbtLogEntity) -> Unit) {
    val unitLabel = temperatureUnitLabel(unit)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.temp_history_title), style = MaterialTheme.typography.titleMedium)
            series.asReversed().forEach { entry ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(formatDate(entry.date), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(
                                if (entry.sourceCode == DataSource.MANUAL.code) R.string.temp_source_manual else R.string.temp_source_hc,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.temp_value, TemperatureFormat.value(entry.tempMilliC, unit), unitLabel),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { onDelete(entry) }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.temp_history_delete))
                    }
                }
            }
        }
    }
}

private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFormatter)
