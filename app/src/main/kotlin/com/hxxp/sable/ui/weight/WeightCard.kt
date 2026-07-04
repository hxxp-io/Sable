package com.hxxp.sable.ui.weight

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R

/**
 * The compact weight entry point on the Today screen (Task 5): shows the current weight + neutral trend
 * (or a "track your weight" prompt when empty) and opens the full [WeightScreen] on tap. Shares the
 * Activity-scoped [WeightViewModel] with the full screen, so both reflect the same live data.
 */
@Composable
fun WeightCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WeightViewModel = viewModel(factory = WeightViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val latest = state.summary.latest
    val openLabel = stringResource(R.string.weight_card_open)

    // Relabel the tap action for TalkBack ("Open weight") while keeping the card's default action.
    Card(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .semantics { onClick(label = openLabel, action = null) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.weight_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (latest != null) {
                    Text(
                        text = stringResource(
                            R.string.weight_value,
                            WeightFormat.value(latest.grams, state.unit),
                            weightUnitLabel(state.unit),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Text(
                text = if (latest == null) {
                    stringResource(R.string.weight_card_prompt)
                } else {
                    weightTrendText(state.summary.recentTrend, state.unit)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
