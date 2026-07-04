package com.hxxp.sable.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.ui.common.FlowIntensitySelector
import com.hxxp.sable.ui.health.TemperatureCard
import com.hxxp.sable.ui.tracker.TrackerLog
import com.hxxp.sable.ui.weight.WeightCard

/**
 * Today (UX-UI-GUIDE.md §3): the one-tap LOGGING surface — log period start/end and today's flow. The
 * glanceable cycle graphic lives on the Cycle tab ([CycleScreen]); this screen is the "act now" view.
 * Shares the one [HomeViewModel] with Cycle. All colour via theme roles; touch targets ≥48dp; the
 * one-off confirmation snackbars are hosted at the app shell ([SableApp]).
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenWeight: () -> Unit,
    onOpenTemperature: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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

        // Weight (Task 5): compact current + trend card; opens the full weight screen.
        WeightCard(onOpen = onOpenWeight)

        // Temperature (Task 6): compact latest BBT; opens the full temperature screen.
        TemperatureCard(onOpen = onOpenTemperature)

        // Daily trackers (Tasks 2–4): mood/discharge/symptoms/etc., activity, and movement. Its own
        // ViewModel; lays out a plain Column inside this scroll (no nested scroll).
        TrackerLog()
    }
}

/** The primary one-tap period-log affordance. Shared by Today ([HomeScreen]) and the home ([CycleScreen]). */
@Composable
internal fun PeriodAction(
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
