package com.hxxp.sable.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.hxxp.sable.R

/** One entry in an [InfoDialog]: a heading, its explanation, and an optional leading visual. */
data class InfoDialogSection(
    val title: String,
    val body: String,
    /** Optional decorative mark shown before the title (e.g. a tinted droplet). Semantics-free. */
    val leading: (@Composable () -> Unit)? = null,
)

/**
 * A read-only explainer modal — a lightbox: a title, a SCROLLABLE body of heading → explanation entries,
 * an optional intro and footnote, and one close action.
 *
 * This is a deliberate departure from the app's usual inline-disclosure idiom ("How Sable predicts this"
 * on Insights): the body describes every option in full, which inline would push the logging surface down
 * a screenful. One shared component rather than a copy per section, so the accessibility and honesty
 * treatment can't drift between them.
 *
 * Accessibility (UX-UI-GUIDE.md §2): the title and every entry title are TalkBack headings, so a
 * screen-reader user can jump between options and then swipe once to hear that option's explanation,
 * rather than wading through one long paragraph; the body scrolls so nothing becomes unreachable as text
 * grows; the close action is ≥48dp. Back and tap-outside both dismiss via `onDismissRequest`, which is
 * what gives predictive back for free — no `BackHandler` (that would be wrong inside a Dialog).
 *
 * Privacy (Part E): a Compose `Dialog` gets its own window, so [SecureFlagPolicy.Inherit] is passed
 * EXPLICITLY to keep `FLAG_SECURE` (set on the host Activity) covering this surface too. It is also the
 * platform default — stated here so an audit can see the decision rather than infer it.
 *
 * Content contract: this component renders whatever it is given, and every caller's copy must be
 * descriptive and non-diagnostic (guardrail #5). [footnote] is the place for the "this is a log, not an
 * assessment" line.
 */
@Composable
fun InfoDialog(
    title: String,
    sections: List<InfoDialogSection>,
    onDismiss: () -> Unit,
    intro: String? = null,
    footnote: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.Inherit),
        title = {
            Text(text = title, modifier = Modifier.semantics { heading() })
        },
        text = {
            // M3 measures the dialog's text slot with a bounded max height (it sits in a weight(1f,
            // fill = false) box), so this inner scroll is what keeps a long body reachable rather than
            // clipped. FlowAppearanceSectionsTest reaches the final entry via performScrollTo to prove it.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (intro != null) {
                    Text(
                        text = intro,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                sections.forEach { section ->
                    // Deliberately NOT semantics(mergeDescendants = true): merging would pull the title's
                    // heading() up onto the combined node, so heading-navigation would land on a node
                    // whose text is the title AND the whole paragraph — the opposite of letting a user
                    // jump between options, and semantically false (a paragraph is not a heading).
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            section.leading?.invoke()
                            Text(
                                text = section.title,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        Text(
                            text = section.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (footnote != null) {
                    Text(
                        text = footnote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.sheet_close))
            }
        },
    )
}
