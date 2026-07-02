package com.example.sable.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.sable.R
import com.example.sable.data.db.entity.FlowIntensity

/** Localised label for a flow intensity (single source so Home + the log sheet stay consistent). */
@Composable
fun flowLabel(intensity: FlowIntensity): String = stringResource(
    when (intensity) {
        FlowIntensity.SPOTTING -> R.string.flow_spotting
        FlowIntensity.LIGHT -> R.string.flow_light
        FlowIntensity.MEDIUM -> R.string.flow_medium
        FlowIntensity.HEAVY -> R.string.flow_heavy
        FlowIntensity.FLOODING -> R.string.flow_flooding
    },
)

/**
 * A wrapping row of selectable flow-intensity chips (spotting → flooding). Tapping the selected chip
 * clears it. Reused by Home and the calendar log sheet.
 *
 * Accessibility (UX-UI-GUIDE.md §2): each chip is ≥48dp tall (`heightIn(min = 48.dp)`) with ≥8dp
 * spacing; FilterChip announces its label and selected state to TalkBack. Colours come only from the
 * FilterChip's theme roles — no raw hex.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowIntensitySelector(
    selected: FlowIntensity?,
    onSelect: (FlowIntensity) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowIntensity.entries.forEach { intensity ->
            val isSelected = selected == intensity
            FilterChip(
                selected = isSelected,
                onClick = { if (isSelected) onClear() else onSelect(intensity) },
                label = { Text(flowLabel(intensity)) },
                leadingIcon = if (isSelected) {
                    { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
                } else {
                    null
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}
