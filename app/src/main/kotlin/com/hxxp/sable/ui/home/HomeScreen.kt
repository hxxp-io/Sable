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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.ui.common.FlowColorSection
import com.hxxp.sable.ui.common.FlowIntensitySelector
import com.hxxp.sable.ui.common.FlowTextureSection
import com.hxxp.sable.ui.health.TemperatureCard
import com.hxxp.sable.ui.tracker.TrackerLog
import com.hxxp.sable.ui.tracker.TrackerViewModel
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
    // One TrackerViewModel for this screen, shared by the two flow-appearance sections and the tracker
    // grid (they all read/write the same day's tracker selections).
    val trackerViewModel: TrackerViewModel = viewModel(factory = TrackerViewModel.Factory)
    val trackerSelections by trackerViewModel.selected.collectAsStateWithLifecycle()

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
        PeriodLoggingSections(
            bleedingToday = state.bleedingToday,
            flow = state.todayFlow,
            appearanceSelected = trackerSelections,
            onStarted = viewModel::onPeriodStartedToday,
            onEnded = viewModel::onPeriodEndedToday,
            onReopen = viewModel::onReopenPeriod,
            onSelectFlow = viewModel::onSetFlowToday,
            onClearFlow = viewModel::onClearFlowToday,
            onToggleAppearance = trackerViewModel::onToggle,
        )

        // Weight (Task 5): compact current + trend card; opens the full weight screen.
        WeightCard(onOpen = onOpenWeight)

        // Temperature (Task 6): compact latest BBT; opens the full temperature screen.
        TemperatureCard(onOpen = onOpenTemperature)

        // Daily trackers (Tasks 2–4): mood/discharge/symptoms/etc., activity, and movement. Lays out a
        // plain Column inside this scroll (no nested scroll). Shares the ViewModel with the two
        // appearance sections above, which is why it is passed in rather than defaulted.
        TrackerLog(viewModel = trackerViewModel)
    }
}

/**
 * The period-logging block of Today, in its required order: the one-tap period action, then **Today's
 * flow**, then the two optional appearance logs that describe that flow (colour, then texture).
 *
 * Extracted from [HomeScreen] and `internal` for one reason: the ordering is a requirement, not a
 * preference ("two new optional selections BELOW Today's flow"), and the rest of the screen's children
 * build their own ViewModels, so the whole screen cannot be composed in a test. This block takes plain
 * parameters, so [com.hxxp.sable.ui.home.HomeLoggingOrderTest] can assert the vertical order for real
 * instead of trusting the source to stay in the right sequence.
 */
@Composable
internal fun PeriodLoggingSections(
    bleedingToday: BleedingToday,
    flow: FlowIntensity?,
    appearanceSelected: Set<TrackerOption>,
    onStarted: () -> Unit,
    onEnded: () -> Unit,
    onReopen: () -> Unit,
    onSelectFlow: (FlowIntensity) -> Unit,
    onClearFlow: () -> Unit,
    onToggleAppearance: (TrackerOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PeriodAction(
            bleedingToday = bleedingToday,
            onStarted = onStarted,
            onEnded = onEnded,
            onReopen = onReopen,
        )

        FlowSection(selected = flow, onSelect = onSelectFlow, onClear = onClearFlow)

        // Optional flow APPEARANCE (colour + texture), directly under the flow tier they describe. Both
        // are stored through the daily-tracker model, sharing one TrackerViewModel with the daily trackers
        // further down — one observer, one source of truth for today's selections. They contribute to NO
        // prediction, score or flag; see FlowAppearanceSections.kt for the honesty contract.
        FlowColorSection(selected = appearanceSelected, onToggle = onToggleAppearance)
        FlowTextureSection(selected = appearanceSelected, onToggle = onToggleAppearance)
    }
}

/**
 * The primary one-tap period-log affordance, on Today only ([CycleScreen] deliberately carries no
 * logging button — see its KDoc).
 *
 * The `when` is EXHAUSTIVE over [BleedingToday] on purpose. [BleedingToday.ENDED_TODAY] must keep its
 * own arm: it is the only state offering "Still going", which is the sole way to undo a mistakenly
 * logged end. Collapsing it into [BleedingToday.NONE] would render "Period started today" instead, and
 * tapping that inserts a SECOND period row starting today — splitting one cycle in two and corrupting
 * every downstream cycle-length statistic. [com.hxxp.sable.ui.home.PeriodActionTest] guards this.
 */
@Composable
internal fun PeriodAction(
    bleedingToday: BleedingToday,
    onStarted: () -> Unit,
    onEnded: () -> Unit,
    onReopen: () -> Unit,
) {
    when (bleedingToday) {
        BleedingToday.IN_PROGRESS -> Button(
            onClick = onEnded,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.home_action_period_ended))
        }

        BleedingToday.ENDED_TODAY -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

        BleedingToday.NONE -> Button(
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
            // A heading like every other section title on this screen — without it, a TalkBack user
            // navigating by heading jumps straight past the primary flow selector to "Flow color".
            modifier = Modifier.semantics { heading() },
        )
        FlowIntensitySelector(selected = selected, onSelect = onSelect, onClear = onClear)
    }
}
