package com.hxxp.sable.ui.health

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R
import com.hxxp.sable.ui.settings.PrivacyPolicyBody
import com.hxxp.sable.ui.theme.SableTheme

/**
 * The Health Connect "permissions rationale" screen (Tasks 6/7). Health Connect requires an exported
 * activity that answers `ACTION_SHOW_PERMISSIONS_RATIONALE` (≤ API 33) / `VIEW_PERMISSION_USAGE`
 * (API 34+) so the user can see WHY an app wants their health data before granting it.
 *
 * It also renders the FULL privacy policy ([PrivacyPolicyBody]). Health Connect's developer
 * requirements and Play's health-data policy expect the policy to be presented on the surface shown
 * before a health-permission grant, and this is that surface. Sharing the composable with the
 * Settings page means the two texts cannot drift apart.
 *
 * SECURITY (MASVS-PLATFORM): although exported, this activity holds NO health data, reads NO intent
 * extras, and touches NO database — it renders only static, bundled text. So being exported is safe.
 * FLAG_SECURE is set for consistency with the rest of the app.
 */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            SableTheme { RationaleContent() }
        }
    }
}

@Composable
private fun RationaleContent() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.hc_rationale_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                text = stringResource(R.string.hc_rationale_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                text = stringResource(R.string.privacy_policy_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            PrivacyPolicyBody()
        }
    }
}
