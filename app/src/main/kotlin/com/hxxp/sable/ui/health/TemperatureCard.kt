package com.hxxp.sable.ui.health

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
 * The compact Temperature entry point on the Today screen (Task 6): shows the latest basal temperature
 * (or a prompt), and opens the full [TemperatureScreen]. Shares the Activity-scoped [TemperatureViewModel].
 */
@Composable
fun TemperatureCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TemperatureViewModel = viewModel(factory = TemperatureViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val latest = state.series.lastOrNull()
    val openLabel = stringResource(R.string.temp_card_open)

    Card(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().semantics { onClick(label = openLabel, action = null) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.temp_card_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (latest != null) {
                    Text(
                        stringResource(R.string.temp_value, TemperatureFormat.value(latest.tempMilliC, state.unit), temperatureUnitLabel(state.unit)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            if (latest == null) {
                Text(
                    stringResource(R.string.temp_card_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
