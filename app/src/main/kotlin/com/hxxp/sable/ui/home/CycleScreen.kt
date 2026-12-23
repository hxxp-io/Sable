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

    // Two zones, deliberately separated: the card sits in a scrolling area that takes all the space
    // that's going, and the fine print sits under it at the foot of the page. Keeping the disclaimers
    // OUT of the card is what stops the graphic reading as a stack of captions.
    //
    // The footnotes are an unweighted child, so they are measured at their natural height first and the
    // scroll area gets the remainder — meaning they can never be squeezed out, and at a large font scale
    // the card scrolls rather than the disclaimers truncating.
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CycleSafetyNotes(state = state)
            if (!state.hasAnyData) {
                EmptyState(onLogFirstPeriod = viewModel::onPeriodStartedToday)
            } else {
                // The calm glance surface: just the cycle graphic. Period start/end logging lives on the
                // Today tab and the Calendar (which also fills in past days) — so no logging button here.
                CycleWheelCard(state = state)
            }
        }

        // Page-level fine print, outside the card. Nothing to qualify before the first period is logged.
        if (state.hasAnyData) {
            CycleFootnotes(state = state)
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
