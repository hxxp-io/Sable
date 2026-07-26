package com.hxxp.sable.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.ui.theme.LocalFlowSwatches
import com.hxxp.sable.ui.tracker.flowAppearanceOptionDescriptionRes
import com.hxxp.sable.ui.tracker.trackerOptionLabelRes

/**
 * The two OPTIONAL flow-appearance logs that sit directly under "Today's flow": **colour** (droplet chips
 * tinted the actual colour) and **texture** (single-word chips). Each has a small info affordance opening
 * a scrollable [InfoDialog] that describes every option in full.
 *
 * ── WHAT THESE ARE, AND ARE NOT (the honesty contract for this whole file) ───────────────────────────
 * They are **self-observation vocabulary**. Menstrual blood colour is not a validated clinical signal: a
 * systematic review of menstrual-cycle measurement instruments found that no instrument measures blood
 * colour, and colour appears in no FIGO System 1 axis, no ACOG Committee Opinion 651 parameter and no
 * NICE NG88 history item. So this surface lets a user record what she saw and read plain, hedged general
 * information — nothing more. Structurally, these selections feed **no** prediction, **no** PBAC/HMB
 * score, **no** `CycleFlag` and no phase inference; storing them in `tracker_logs` rather than on
 * `flow_logs` is what makes that isolation impossible to undo by accident (see `TrackerCategory`).
 *
 * The popular "what it means" mappings are deliberately absent everywhere in this file and its copy —
 * two of them are cause attribution ("clots = miscarriage / fibroid", banned outright by guardrail #5),
 * two are health verdicts ("thick / bright red = a normal healthy period", unearned reassurance that can
 * suppress help-seeking), and the rest are unsourced or contradicted by direct measurement.
 *
 * ── Accessibility (UX-UI-GUIDE.md §2) ───────────────────────────────────────────────────────────────
 * Every chip is a ≥48dp `FilterChip` announcing its label and selected state; the section title is a
 * TalkBack heading; the info button is a 48dp `IconButton` with a title-specific description (so several
 * on one screen never all announce "info"). The droplet is decorative — the WORD carries the meaning, and
 * selection is signalled by a check glyph, the chip fill AND `selected` semantics, so colour is never a
 * lone cue (WCAG 1.4.1).
 */

/** Colour: a single-select row of droplet chips + its explainer. */
@Composable
fun FlowColorSection(
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowAppearanceSection(
        titleRes = R.string.flow_color_title,
        infoTitleRes = R.string.flow_color_info_title,
        infoIntroRes = R.string.flow_color_info_intro,
        infoFootnoteRes = R.string.flow_appearance_info_footnote,
        optionA11yRes = R.string.flow_color_option_a11y,
        options = TrackerOption.forCategory(TrackerCategory.FLOW_COLOR),
        selected = selected,
        onToggle = onToggle,
        withDroplet = true,
        singleSelect = TrackerCategory.FLOW_COLOR.singleSelect,
        modifier = modifier,
    )
}

/** Texture: a multi-select row of single-word chips + its explainer. */
@Composable
fun FlowTextureSection(
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowAppearanceSection(
        titleRes = R.string.flow_texture_title,
        infoTitleRes = R.string.flow_texture_info_title,
        infoIntroRes = R.string.flow_texture_info_intro,
        infoFootnoteRes = R.string.flow_appearance_info_footnote,
        optionA11yRes = R.string.flow_texture_option_a11y,
        options = TrackerOption.forCategory(TrackerCategory.FLOW_TEXTURE),
        selected = selected,
        onToggle = onToggle,
        withDroplet = false,
        singleSelect = TrackerCategory.FLOW_TEXTURE.singleSelect,
        modifier = modifier,
    )
}

/**
 * The shared shape of both sections: `title + info button` header, then a wrapping chip row, and the
 * explainer dialog when asked for. Spacing matches the sibling flow section on Today (8dp inside the
 * section; the parent column supplies the gap between sections).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowAppearanceSection(
    titleRes: Int,
    infoTitleRes: Int,
    infoIntroRes: Int,
    infoFootnoteRes: Int,
    optionA11yRes: Int,
    options: List<TrackerOption>,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    withDroplet: Boolean,
    singleSelect: Boolean,
    modifier: Modifier = Modifier,
) {
    var showInfo by rememberSaveable(titleRes) { mutableStateOf(false) }
    val title = stringResource(titleRes)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            // IconButton is 48dp by default, so the target floor is met without an explicit heightIn.
            // The description names WHICH section, so two info buttons on one screen stay distinguishable.
            IconButton(onClick = { showInfo = true }) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.flow_appearance_info_open, title),
                )
            }
        }

        FlowRow(
            // A single-select row is a radio group: selectableGroup() tells TalkBack the options are
            // mutually exclusive and gives "n of m" position, instead of announcing six independent
            // checkboxes (M3's SelectableChip sets Role.Checkbox internally).
            modifier = if (singleSelect) Modifier.selectableGroup() else Modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val isSelected = option in selected
                val label = stringResource(trackerOptionLabelRes(option))
                // "Maroon" → "Maroon flow color": resolved HERE, in composable scope, because the
                // semantics{} lambda below is not composable.
                val spoken = stringResource(optionA11yRes, label)
                FilterChip(
                    selected = isSelected,
                    // Tap-again clears, matching FlowIntensitySelector. The repository handles the rest:
                    // a single-select category replaces its group atomically, a multi-select one flips
                    // just this option.
                    onClick = { onToggle(option) },
                    label = { Text(label) },
                    leadingIcon = if (withDroplet) {
                        { Droplet(tint = LocalFlowSwatches.current.of(option)) }
                    } else if (isSelected) {
                        { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    // When a droplet occupies the leading slot the check moves to the trailing slot, so a
                    // non-colour selected cue is always present in both variants.
                    trailingIcon = if (withDroplet && isSelected) {
                        { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    // Spoken label is section-qualified ("Watery flow", "Maroon flow color") while the
                    // VISIBLE label stays a single word. Without this, a TalkBack user swiping the Today
                    // screen linearly hears "Watery" twice — once here and once in the Discharge tracker
                    // further down — with nothing to tell the two apart. Role.RadioButton corrects M3's
                    // internal Role.Checkbox for the mutually-exclusive colour row.
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = spoken
                            if (singleSelect) role = Role.RadioButton
                        },
                )
            }
        }
    }

    if (showInfo) {
        InfoDialog(
            title = stringResource(infoTitleRes),
            intro = stringResource(infoIntroRes),
            footnote = stringResource(infoFootnoteRes),
            sections = options.map { option ->
                InfoDialogSection(
                    title = stringResource(trackerOptionLabelRes(option)),
                    body = stringResource(flowAppearanceOptionDescriptionRes(option)),
                    leading = if (withDroplet) {
                        { Droplet(tint = LocalFlowSwatches.current.of(option)) }
                    } else {
                        null
                    },
                )
            },
            onDismiss = { showInfo = false },
        )
    }
}
