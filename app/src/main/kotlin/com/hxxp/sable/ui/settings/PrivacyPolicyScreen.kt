package com.hxxp.sable.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R

/**
 * The full privacy policy, in-app.
 *
 * WHY IN-APP AND NOT JUST A LINK (Part E / Play policy): Google Play's User Data policy requires a
 * privacy policy link in Play Console *and* "a privacy policy link or text within the app itself".
 * Health Connect additionally expects the policy to be reachable from the permissions-rationale
 * surface. Shipping the text rather than a link is the honest choice for an app that holds no
 * INTERNET permission — a link would be dead inside the app, and a policy the user cannot open
 * offline is not really "within the app".
 *
 * The same [PrivacyPolicyBody] is rendered by both this Settings page and
 * [com.hxxp.sable.ui.health.PermissionsRationaleActivity], so the two can never drift apart.
 *
 * HONESTY RULE: the copy in strings.xml must remain true of the code. It currently asserts no
 * network, no accounts, no analytics, no cloud backup, read-only Health Connect, and a working
 * delete-everything — all of which hold as of this commit. Any change to those facts changes this
 * text in the same commit.
 */
object PrivacyPolicy {

    /**
     * The public URL where the same policy is hosted.
     *
     * Play Console REQUIRES a live, publicly accessible, non-geofenced URL (no PDFs) — that field
     * cannot be satisfied from inside the app, so it remains a human task before the first upload.
     * Left deliberately EMPTY rather than pointing at a placeholder: shipping a URL that 404s is
     * worse than shipping none, and an empty value simply hides the row. Fill it in when the policy
     * is hosted, and the app will start showing it.
     */
    const val URL: String = ""
}

/**
 * The policy text itself, as a plain vertical stack of sections. Caller supplies scrolling and
 * padding so this can be embedded in a Settings page or a standalone activity.
 */
@Composable
fun PrivacyPolicyBody(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PolicySection(R.string.privacy_short_title, R.string.privacy_short_body)
        PolicySection(R.string.privacy_collect_title, R.string.privacy_collect_body)
        PolicySection(R.string.privacy_store_title, R.string.privacy_store_body)
        PolicySection(R.string.privacy_cloud_title, R.string.privacy_cloud_body)
        PolicySection(R.string.privacy_hc_title, R.string.privacy_hc_body)
        PolicySection(R.string.privacy_leaves_title, R.string.privacy_leaves_body)
        PolicySection(R.string.privacy_delete_title, R.string.privacy_delete_body)
        PolicySection(R.string.privacy_children_title, R.string.privacy_children_body)
        PolicySection(R.string.privacy_changes_title, R.string.privacy_changes_body)
        PolicySection(R.string.privacy_contact_title, R.string.privacy_contact_body)

        // Rendered only once a hosted policy exists (see PrivacyPolicy.URL).
        if (PrivacyPolicy.URL.isNotBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.privacy_url_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = PrivacyPolicy.URL,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun PolicySection(titleRes: Int, bodyRes: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(bodyRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The Settings → Privacy policy page. */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    SettingsScaffold(titleRes = R.string.privacy_policy_title, onBack = onBack) { modifier ->
        PrivacyPolicyBody(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        )
    }
}
