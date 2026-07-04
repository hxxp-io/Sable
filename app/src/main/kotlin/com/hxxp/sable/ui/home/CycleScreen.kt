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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R

/**
 * Cycle (the launch home, leftmost bottom-nav destination): the glanceable "where am I in my cycle"
 * view — the [CycleWheelCard] graphic (or, on first run, the plain-language privacy welcome + a one-tap
 * "log your first period"). Logging lives on the Today tab; this screen is the calm glance surface
 * (UX-UI-GUIDE.md §5). Shares the one [HomeViewModel] with Today, so both stay in sync.
 */
@Composable
fun CycleScreen(viewModel: HomeViewModel, modifier: Modifier = Modifier) {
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
        if (!state.hasAnyData) {
            EmptyState(onLogFirstPeriod = viewModel::onPeriodStartedToday)
        } else {
            CycleWheelCard(state = state)
            // One-tap period logging on the home (UX-UI-GUIDE §1: a prominent home action for
            // "log today"); the fuller logging (period + flow detail) lives on the Today tab.
            PeriodAction(
                isBleeding = state.isCurrentlyBleeding,
                isOngoing = state.currentPeriodIsOngoing,
                onStarted = viewModel::onPeriodStartedToday,
                onEnded = viewModel::onPeriodEndedToday,
                onReopen = viewModel::onReopenPeriod,
            )
        }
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
