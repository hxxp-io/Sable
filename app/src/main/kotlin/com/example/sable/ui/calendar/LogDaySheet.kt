package com.example.sable.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.sable.R
import com.example.sable.data.db.entity.FlowIntensity
import com.example.sable.ui.common.FlowIntensitySelector
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Bottom sheet to log/edit a single calendar day (opened by tapping a past-or-today cell). Progressive
 * disclosure (UX-UI-GUIDE.md §3): the common actions (mark start, set flow) are front-and-centre; the
 * "ended this day" action appears only when there is an open period it can close. All actions are
 * ≥48dp; colours from theme roles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDaySheet(
    detail: DayDetail,
    onDismiss: () -> Unit,
    onStartPeriod: (Long) -> Unit,
    onRemovePeriodStart: (Long) -> Unit,
    onEndPeriod: (periodId: Long, epochDay: Long) -> Unit,
    onSetFlow: (Long, FlowIntensity) -> Unit,
    onClearFlow: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateLabel = remember(detail.epochDay) {
        LocalDate.ofEpochDay(detail.epochDay)
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.sheet_title, dateLabel),
                style = MaterialTheme.typography.titleLarge,
            )

            if (detail.isPeriodStart) {
                OutlinedButton(
                    onClick = { onRemovePeriodStart(detail.epochDay) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_start_remove))
                }
            } else {
                Button(
                    onClick = { onStartPeriod(detail.epochDay) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_start_add))
                }
            }

            if (detail.endablePeriodId != null) {
                OutlinedButton(
                    onClick = { onEndPeriod(detail.endablePeriodId, detail.epochDay) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.sheet_period_end_here))
                }
            }

            Text(
                text = stringResource(R.string.sheet_flow_label),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowIntensitySelector(
                selected = detail.flow,
                onSelect = { onSetFlow(detail.epochDay, it) },
                onClear = { onClearFlow(detail.epochDay) },
            )

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.sheet_close))
            }
        }
    }
}
