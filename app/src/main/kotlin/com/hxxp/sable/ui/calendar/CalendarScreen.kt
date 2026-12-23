package com.hxxp.sable.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.domain.calendar.DayCell
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * Calendar (UX-UI-GUIDE.md §1 destination 2): logged history on a month grid. Tapping a past-or-today
 * cell opens the [LogDaySheet] (≤2 taps to log any historical day). Period days are tinted with the
 * `primaryContainer` role; a filled dot marks logged flow, a small ring marks any symptom, mood or event
 * entry (shape, not colour, tells them apart); today gets an outline ring. Future days
 * are shown but not loggable. All colour via theme roles; each cell is ≥48dp with a spoken description.
 */
@Composable
fun CalendarScreen(
    modifier: Modifier = Modifier,
    viewModel: CalendarViewModel = viewModel(factory = CalendarViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val detail by viewModel.selectedDayDetail.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            // The ONLY screen that lacked one. The grid needs ~470dp (header + 6 week rows + legend);
            // the manifest sets no screenOrientation, so in landscape the content area is ~200dp and
            // the last week rows plus the legend were clipped with no way to reach them. Large
            // display/font sizes do the same in portrait.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MonthHeader(
            yearMonth = state.yearMonth,
            onPrevious = viewModel::showPreviousMonth,
            onNext = viewModel::showNextMonth,
        )
        WeekdayHeader(firstDayOfWeek = state.firstDayOfWeek)
        state.weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { cell ->
                    if (cell == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        DayCellView(
                            cell = cell,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.openDay(cell.epochDay) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.heightIn(min = 4.dp))
        Legend()
    }

    detail?.let { d ->
        LogDaySheet(
            detail = d,
            onDismiss = viewModel::closeDay,
            onStartPeriod = viewModel::startPeriodOn,
            onRemovePeriodStart = viewModel::removePeriodStartOn,
            onEndPeriod = viewModel::endPeriodOn,
            onSetFlow = viewModel::setFlowOn,
            onClearFlow = viewModel::clearFlowOn,
            onSetFlowDetail = viewModel::setFlowDetailOn,
            onEditPeriodDates = viewModel::updatePeriodDates,
            onToggleTracker = viewModel::toggleTrackerOn,
        )
    }
}

@Composable
private fun MonthHeader(yearMonth: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit) {
    val label = remember(yearMonth) {
        yearMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onPrevious) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.calendar_previous_month),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onNext) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.calendar_next_month),
            )
        }
    }
}

@Composable
private fun WeekdayHeader(firstDayOfWeek: DayOfWeek) {
    val labels = remember(firstDayOfWeek) {
        (0..6).map { firstDayOfWeek.plus(it.toLong()).getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics {},
            )
        }
    }
}

@Composable
private fun DayCellView(cell: DayCell, modifier: Modifier, onClick: () -> Unit) {
    val description = dayCellDescription(cell)
    val logActionLabel = stringResource(R.string.calendar_day_log_action)
    val activate = onClick
    val periodBg = MaterialTheme.colorScheme.primaryContainer
    val onPeriod = MaterialTheme.colorScheme.onPrimaryContainer
    val accent = MaterialTheme.colorScheme.primary // used for today ring, period bar, and flow dot
    val flowDot = if (cell.inPeriod) onPeriod else accent

    val baseTextColor = when {
        cell.inPeriod -> onPeriod
        // Future days are non-interactive; keep them muted but still readable (≥3:1), not the 0.38
        // "disabled" alpha that dips below contrast.
        cell.isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    // ORDER MATTERS for the touch target. Modifiers apply outside-in, so `.heightIn(48).padding(2)`
    // reserved 48dp and then INSET the clickable area to 44dp - under the 48dp accessibility floor
    // the UX guide calls non-negotiable. Padding first makes it outer spacing, leaving the full 48dp
    // interactive.
    var cellModifier = modifier
        .padding(2.dp)
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(12.dp))
    if (cell.inPeriod) cellModifier = cellModifier.background(periodBg)
    if (cell.isToday) cellModifier = cellModifier.border(2.dp, accent, RoundedCornerShape(12.dp))
    if (!cell.isFuture) cellModifier = cellModifier.clickable(onClick = onClick)
    // clearAndSetSemantics gives one clean spoken description, but we must RE-DECLARE the click
    // action + Button role for loggable cells (clearing would otherwise drop the action `clickable`
    // added, so TalkBack couldn't activate "log this day"). Future cells are non-interactive.
    cellModifier = cellModifier.clearAndSetSemantics {
        contentDescription = description
        if (!cell.isFuture) {
            role = Role.Button
            onClick(label = logActionLabel) { activate(); true }
        }
    }

    Box(modifier = cellModifier) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = cell.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = baseTextColor,
                fontWeight = if (cell.isPeriodStart) FontWeight.Bold else FontWeight.Normal,
            )
            Row(
                modifier = Modifier.height(6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (cell.flowIntensityCode != null) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(flowDot))
                }
                if (cell.hasTrackerLog) {
                    Box(Modifier.size(6.dp).border(1.5.dp, flowDot, CircleShape))
                }
            }
            // Accessibility (WCAG 1.4.11): the soft primaryContainer tint alone is < 3:1 vs surface, so a
            // day inside a period ALSO gets a solid accent bar — a ≥3:1 non-colour-dependent cue that the
            // day is a period day, independent of the faint fill. It sits in this column, with its space
            // always reserved, so large text pushes it down instead of running the marks into it.
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(if (cell.inPeriod) accent else Color.Transparent),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    // Wraps, so four items still fit at large text sizes.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        LegendItem(
            swatch = {
                Box(
                    Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(Modifier.padding(bottom = 2.dp).fillMaxWidth(0.6f).height(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            },
            label = stringResource(R.string.calendar_legend_period),
        )
        LegendItem(
            swatch = { Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) },
            label = stringResource(R.string.calendar_legend_flow),
        )
        LegendItem(
            swatch = { Box(Modifier.size(10.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)) },
            label = stringResource(R.string.calendar_legend_tracker),
        )
        LegendItem(
            swatch = { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))) },
            label = stringResource(R.string.calendar_legend_today),
        )
    }
}

@Composable
private fun LegendItem(swatch: @Composable () -> Unit, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        swatch()
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Build a TalkBack description for a day cell: the full date plus any state suffixes. Not @Composable
 * per se, but reads string resources through the app context via the caller's [stringResource] — so we
 * assemble it here from already-resolved parts.
 */
@Composable
private fun dayCellDescription(cell: DayCell): String {
    val dateText = remember(cell.epochDay) {
        LocalDate.ofEpochDay(cell.epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    }
    val periodSuffix = if (cell.inPeriod) stringResource(R.string.calendar_day_period_suffix) else ""
    val flowSuffix = if (cell.flowIntensityCode != null) stringResource(R.string.calendar_day_flow_suffix) else ""
    val todaySuffix = if (cell.isToday) stringResource(R.string.calendar_day_today_suffix) else ""
    val trackerSuffix = if (cell.hasTrackerLog) stringResource(R.string.calendar_day_tracker_suffix) else ""
    return dateText + periodSuffix + flowSuffix + trackerSuffix + todaySuffix
}
