package com.example.sable.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sable.R
import com.example.sable.data.db.entity.FlowIntensity
import com.example.sable.ui.common.FlowIntensitySelector

/**
 * Home / Today (UX-UI-GUIDE.md §5): glanceable now-state + one-tap logging. Deliberately NO
 * prediction is shown — that is Phase 3; an honest placeholder marks where the range will appear
 * (§B.3: no false precision before the real engine exists). All colour via theme roles; the primary
 * action is a single tap (§3); touch targets ≥48dp; text scales with the system font.
 */
@Composable
fun HomeScreen(
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(resources.getString(message.toStringRes()))
        }
    }

    if (state.loading) {
        Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (!state.hasAnyData) {
            EmptyState(onLogFirstPeriod = viewModel::onPeriodStartedToday)
            return@Column
        }

        StatusCard(cycleDay = state.cycleDay, isBleeding = state.isCurrentlyBleeding)

        PeriodAction(
            isBleeding = state.isCurrentlyBleeding,
            isOngoing = state.currentPeriodIsOngoing,
            onStarted = viewModel::onPeriodStartedToday,
            onEnded = viewModel::onPeriodEndedToday,
            onReopen = viewModel::onReopenPeriod,
        )

        FlowSection(
            selected = state.todayFlow,
            onSelect = viewModel::onSetFlowToday,
            onClear = viewModel::onClearFlowToday,
        )

        PredictionPlaceholder()
    }
}

@Composable
private fun EmptyState(onLogFirstPeriod: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(R.string.home_empty_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.home_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onLogFirstPeriod,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.home_action_period_started))
        }
    }
}

@Composable
private fun StatusCard(cycleDay: Int?, isBleeding: Boolean) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (cycleDay != null) {
                val cycleDayDesc = stringResource(R.string.home_cycle_day_a11y, cycleDay)
                Text(
                    text = stringResource(R.string.home_cycle_day, cycleDay),
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = cycleDayDesc
                    },
                )
            }
            Text(
                text = stringResource(
                    if (isBleeding) R.string.home_bleeding_now else R.string.home_between_periods,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PeriodAction(
    isBleeding: Boolean,
    isOngoing: Boolean,
    onStarted: () -> Unit,
    onEnded: () -> Unit,
    onReopen: () -> Unit,
) {
    when {
        isBleeding && isOngoing -> Button(
            onClick = onEnded,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.home_action_period_ended))
        }

        isBleeding && !isOngoing -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.home_ended_today_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onReopen,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.home_action_reopen))
            }
        }

        else -> Button(
            onClick = onStarted,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.home_action_period_started))
        }
    }
}

@Composable
private fun FlowSection(
    selected: FlowIntensity?,
    onSelect: (FlowIntensity) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.flow_title_today),
            style = MaterialTheme.typography.titleMedium,
        )
        FlowIntensitySelector(selected = selected, onSelect = onSelect, onClear = onClear)
    }
}

@Composable
private fun PredictionPlaceholder() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.home_prediction_placeholder),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

private fun HomeMessage.toStringRes(): Int = when (this) {
    HomeMessage.PERIOD_STARTED -> R.string.msg_period_started
    HomeMessage.PERIOD_ALREADY_LOGGED -> R.string.msg_period_already
    HomeMessage.PERIOD_ENDED -> R.string.msg_period_ended
    HomeMessage.PERIOD_REOPENED -> R.string.msg_period_reopened
    HomeMessage.FLOW_SAVED -> R.string.msg_flow_saved
    HomeMessage.FLOW_CLEARED -> R.string.msg_flow_cleared
}
