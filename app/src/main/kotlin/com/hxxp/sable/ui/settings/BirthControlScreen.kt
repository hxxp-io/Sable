package com.hxxp.sable.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionDateRules.Verdict
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.ui.calendar.DateRow
import com.hxxp.sable.ui.calendar.DayPicker
import com.hxxp.sable.ui.calendar.formatDay
import com.hxxp.sable.ui.common.birthControlEffectsRes
import com.hxxp.sable.ui.common.contraceptionLabelRes
import com.hxxp.sable.ui.common.packScheduleLabelRes
import kotlinx.coroutines.launch

/** Which form is open: a new method in use now, a new past one, or an existing entry. */
private enum class EditorMode { ADD_CURRENT, ADD_PAST, EDIT, STOP }

@Composable
fun BirthControlScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.birthControl.collectAsStateWithLifecycle()
    BirthControlContent(
        state = state,
        onBack = onBack,
        onSave = viewModel::saveBirthControl,
        onDelete = { viewModel.deleteBirthControl(it) },
        onSetNone = { viewModel.setNoBirthControl() },
    )
}

/**
 * What birth control the user is on, and was on. Dates matter as much as the method: they decide which
 * cycles say something about the cycle now (see ContraceptionTimeline).
 */
@Composable
internal fun BirthControlContent(
    state: BirthControlUiState,
    onBack: () -> Unit,
    onSave: suspend (use: ContraceptionUse, lastInjection: Long?) -> Verdict?,
    onDelete: (Long) -> Unit,
    onSetNone: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf<EditorMode?>(null) }
    var editedId by rememberSaveable { mutableLongStateOf(0L) }
    fun open(newMode: EditorMode, id: Long = 0L) {
        editedId = id
        mode = newMode
    }

    SettingsScaffold(
        titleRes = R.string.settings_entry_birth_control,
        onBack = { if (mode == null) onBack() else mode = null },
    ) { modifier ->
        if (state.loading) return@SettingsScaffold
        val openMode = mode
        val edited = (listOfNotNull(state.current) + state.past).firstOrNull { it.id == editedId }
        if (openMode != null && (editedId == 0L || edited != null)) {
            BackHandler { mode = null }
            BirthControlEditor(
                modifier = modifier,
                mode = openMode,
                existing = edited,
                replaced = state.current.takeIf { openMode == EditorMode.ADD_CURRENT },
                today = state.todayEpochDay,
                onSave = onSave,
                onDelete = onDelete,
                onDone = { mode = null },
            )
        } else {
            BirthControlOverview(modifier, state, ::open, onSetNone)
        }
    }
}

@Composable
private fun BirthControlOverview(
    modifier: Modifier,
    state: BirthControlUiState,
    onOpen: (EditorMode, Long) -> Unit,
    onSetNone: () -> Unit,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val current = state.current
        if (current != null) {
            SectionTitle(R.string.birth_control_current)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UseSummary(current)
                    if (current.startEpochDay == null) BodyText(R.string.birth_control_add_start)
                    birthControlEffectsRes(current.method, current.schedule)?.let { BodyText(it) }
                    if (current.method.hasPackSchedule) BodyText(R.string.birth_control_log_hint)
                }
            }
            WideButton(R.string.birth_control_edit) { onOpen(EditorMode.EDIT, current.id) }
            WideButton(R.string.birth_control_change) { onOpen(EditorMode.ADD_CURRENT, 0L) }
            WideButton(R.string.birth_control_stopped) { onOpen(EditorMode.STOP, current.id) }
        } else {
            BodyText(if (state.saysNone) R.string.birth_control_says_none else R.string.birth_control_none_yet)
            WideButton(R.string.birth_control_add) { onOpen(EditorMode.ADD_CURRENT, 0L) }
            if (!state.saysNone) WideButton(R.string.birth_control_set_none, onSetNone)
        }
        if (current == null || !current.method.masksMenstruation) {
            state.injectionWearsOffEpochDay?.let {
                Text(
                    text = stringResource(R.string.birth_control_wearing_off, formatDay(it)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        BodyText(R.string.birth_control_not_protection)

        SectionTitle(R.string.birth_control_past)
        BodyText(
            if (current?.method?.masksMenstruation == true) R.string.birth_control_past_hint_masked
            else R.string.birth_control_past_hint,
        )
        state.past.forEach { use ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { UseSummary(use) }
                    val spoken = stringResource(
                        R.string.birth_control_edit_a11y,
                        stringResource(contraceptionLabelRes(use.method)),
                    )
                    TextButton(
                        onClick = { onOpen(EditorMode.EDIT, use.id) },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spoken },
                    ) { Text(stringResource(R.string.birth_control_edit)) }
                }
            }
        }
        WideButton(R.string.birth_control_add_past) { onOpen(EditorMode.ADD_PAST, 0L) }
    }
}

@Composable
private fun UseSummary(use: ContraceptionUse) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(contraceptionLabelRes(use.method)), style = MaterialTheme.typography.titleMedium)
        if (use.method.hasPackSchedule) BodyText(packScheduleLabelRes(use.schedule))
        val start = use.startEpochDay?.let { formatDay(it) }
        val end = use.endEpochDay?.let { formatDay(it) }
        val dates = when {
            end == null && start == null -> stringResource(R.string.birth_control_since_unknown)
            end == null -> stringResource(R.string.birth_control_since, start.orEmpty())
            use.method == ContraceptionType.INJECTION -> stringResource(R.string.birth_control_last_injection, end)
            start == null -> stringResource(R.string.birth_control_until, end)
            else -> stringResource(R.string.birth_control_range, start, end)
        }
        Text(dates, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BirthControlEditor(
    modifier: Modifier,
    mode: EditorMode,
    existing: ContraceptionUse?,
    replaced: ContraceptionUse?,
    today: Long,
    onSave: suspend (use: ContraceptionUse, lastInjection: Long?) -> Verdict?,
    onDelete: (Long) -> Unit,
    onDone: () -> Unit,
) {
    val inUse = mode == EditorMode.ADD_CURRENT || (mode == EditorMode.EDIT && existing?.endEpochDay == null)
    var method by rememberSaveable { mutableStateOf(existing?.method) }
    var schedule by rememberSaveable { mutableStateOf(existing?.schedule) }
    // A new entry starts with no dates: a guess left in place would quietly misplace every cycle around it.
    var start by rememberSaveable { mutableStateOf(existing?.startEpochDay) }
    var startKnown by rememberSaveable { mutableStateOf(existing == null || existing.startEpochDay != null) }
    var end by rememberSaveable {
        mutableStateOf(
            existing?.endEpochDay ?: today.takeIf { mode == EditorMode.STOP && existing?.method != ContraceptionType.INJECTION },
        )
    }
    val switchingFromInjection = replaced?.method == ContraceptionType.INJECTION
    var lastInjection by rememberSaveable { mutableStateOf<Long?>(null) }
    var stillUsing by rememberSaveable { mutableStateOf(inUse) }
    var picking by rememberSaveable { mutableStateOf<PickedDate?>(null) }
    var refusal by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    LaunchedEffect(refusal) { if (refusal != null) scroll.animateScrollTo(0) }

    Column(
        modifier = modifier.verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        refusal?.let {
            Text(
                text = stringResource(birthControlRefusalRes(it)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        SectionTitle(R.string.birth_control_method)
        Column(Modifier.selectableGroup()) {
            ContraceptionType.entries.filter { it != ContraceptionType.NONE }.forEach { option ->
                RadioRow(contraceptionLabelRes(option), selected = method == option) {
                    method = option
                    refusal = null
                }
            }
        }

        val chosen = method
        if (chosen?.hasPackSchedule == true) {
            SectionTitle(R.string.birth_control_schedule)
            BodyText(R.string.birth_control_schedule_hint)
            Column(Modifier.selectableGroup()) {
                (PackSchedule.entries + null).forEach { option ->
                    RadioRow(packScheduleLabelRes(option), selected = schedule == option) { schedule = option }
                }
            }
        }

        val injection = chosen == ContraceptionType.INJECTION
        Column {
            DateRow(
                label = stringResource(
                    if (injection) R.string.birth_control_started_injection else R.string.birth_control_started,
                ),
                value = if (startKnown) dayOrPrompt(start) else stringResource(R.string.birth_control_not_known),
                enabled = startKnown,
                onClick = { picking = PickedDate.START },
            )
            CheckRow(R.string.birth_control_dont_remember, checked = !startKnown) {
                startKnown = !it
                refusal = null
            }
            if (!startKnown) BodyText(R.string.birth_control_unknown_start_cost)
        }
        Column {
            if (!stillUsing) {
                DateRow(
                    label = stringResource(
                        if (injection) R.string.birth_control_ended_injection else R.string.birth_control_ended,
                    ),
                    value = dayOrPrompt(end),
                    enabled = true,
                    onClick = { picking = PickedDate.END },
                )
            }
            if (mode != EditorMode.ADD_PAST) {
                CheckRow(R.string.birth_control_still_using, checked = stillUsing) {
                    stillUsing = it
                    refusal = null
                }
            }
        }
        if (switchingFromInjection && stillUsing) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DateRow(
                    label = stringResource(R.string.birth_control_last_injection_before_switch),
                    value = dayOrPrompt(lastInjection),
                    enabled = true,
                    onClick = { picking = PickedDate.LAST_INJECTION },
                )
                BodyText(R.string.birth_control_last_injection_hint)
            }
        }

        Button(
            enabled = chosen != null && !saving && (start != null || !startKnown) && (end != null || stillUsing) &&
                (lastInjection != null || !switchingFromInjection || !stillUsing),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                saving = true
                scope.launch {
                    val verdict = try {
                        onSave(
                            ContraceptionUse(
                                id = existing?.id ?: 0L,
                                method = chosen ?: return@launch,
                                schedule = schedule.takeIf { chosen.hasPackSchedule },
                                startEpochDay = start.takeIf { startKnown },
                                endEpochDay = end.takeIf { !stillUsing },
                            ),
                            lastInjection,
                        )
                    } finally {
                        saving = false
                    }
                    if (verdict == Verdict.OK) onDone() else refusal = verdict?.name ?: SAVE_FAILED
                }
            },
        ) { Text(stringResource(R.string.birth_control_save)) }

        if (mode == EditorMode.EDIT && existing != null) {
            TextButton(
                enabled = !saving,
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.birth_control_delete)) }
        }
    }

    picking?.let { date ->
        DayPicker(
            initial = when (date) {
                PickedDate.START -> start
                PickedDate.END -> end
                PickedDate.LAST_INJECTION -> lastInjection
            } ?: today,
            earliest = when (date) {
                PickedDate.START -> null
                PickedDate.END -> start.takeIf { startKnown }
                PickedDate.LAST_INJECTION -> replaced?.startEpochDay
            },
            latest = today,
            current = null,
            onPicked = {
                when (date) {
                    PickedDate.START -> start = it
                    PickedDate.END -> end = it
                    PickedDate.LAST_INJECTION -> lastInjection = it
                }
                refusal = null
                picking = null
            },
            onDismiss = { picking = null },
        )
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
            title = { Text(stringResource(R.string.birth_control_delete_title)) },
            text = { Text(stringResource(R.string.birth_control_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(existing.id)
                    onDone()
                }) { Text(stringResource(R.string.birth_control_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Which date the open picker sets. */
private enum class PickedDate { START, END, LAST_INJECTION }

@Composable
private fun dayOrPrompt(day: Long?): String = day?.let { formatDay(it) } ?: stringResource(R.string.birth_control_choose_date)

private const val SAVE_FAILED = "FAILED"

private fun birthControlRefusalRes(code: String): Int = when (code) {
    Verdict.IN_FUTURE.name -> R.string.birth_control_error_future
    Verdict.END_BEFORE_START.name -> R.string.birth_control_error_end_before_start
    Verdict.OVERLAPS_ANOTHER.name -> R.string.birth_control_error_overlaps
    Verdict.NEEDS_START.name -> R.string.birth_control_error_needs_start
    Verdict.NEEDS_LAST_INJECTION.name -> R.string.birth_control_error_needs_last_injection
    else -> R.string.birth_control_error_failed
}

@Composable
private fun SectionTitle(res: Int) = Text(
    text = stringResource(res),
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.semantics { heading() },
)

@Composable
private fun BodyText(res: Int) = Text(
    text = stringResource(res),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun WideButton(res: Int, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(res))
    }

@Composable
private fun RadioRow(labelRes: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CheckRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyLarge)
    }
}
