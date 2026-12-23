package com.hxxp.sable.ui.settings

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.R
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The order of an export's steps. The system "save as" picker creates the file as soon as it closes, so
 * it must be the LAST thing the user can back out of: opening it before the passphrase left a 0-byte
 * file that looked like a real backup.
 */
@RunWith(AndroidJUnit4::class)
class BackupExportFlowTest {

    @get:Rule
    val rule = createComposeRule()

    /** Every step, in the order it happened. */
    private val events = mutableListOf<String>()

    private val picked = Uri.parse("content://test/backup.sable")
    private var pickerResult: Uri? = picked

    /** Stands in for the system picker: records the launch and answers at once with [pickerResult]. */
    private val fakePicker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                events += "picker"
                dispatchResult(requestCode, pickerResult)
            }
        }
    }

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show() = rule.setContent {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakePicker) {
            SableTheme {
                BackupContent(
                    phase = BackupPhase.Idle,
                    onExportPassphrase = { events += "passphrase:$it" },
                    onExportDestination = { events += "destination:$it" },
                    onImport = { _, _ -> events += "import" },
                    onClearStatus = {},
                    onBack = {},
                )
            }
        }
    }

    private fun openDialog() = rule.onNodeWithText(text(R.string.backup_export_action)).performClick()

    private fun type(first: String, second: String) {
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(first)
        rule.onAllNodes(hasSetTextAction())[1].performTextInput(second)
    }

    @Test
    fun cancellingAtThePassphrase_neverOpensThePicker() {
        show()
        openDialog()
        rule.onNodeWithText(text(R.string.backup_set_passphrase_title)).assertExists()
        rule.onNodeWithText(text(R.string.cancel)).performClick()
        rule.onNodeWithText(text(R.string.backup_set_passphrase_title)).assertDoesNotExist()
        rule.runOnIdle { assertTrue("nothing may have happened, got $events", events.isEmpty()) }
    }

    @Test
    fun aValidPassphrase_isHandedOverBeforeThePickerOpens() {
        show()
        openDialog()
        type("test-pass-1", "test-pass-1")
        rule.onNodeWithText(text(R.string.backup_export_confirm)).assertIsEnabled().performClick()
        rule.runOnIdle {
            assertEquals(listOf("passphrase:test-pass-1", "picker", "destination:$picked"), events)
        }
        rule.onNodeWithText(text(R.string.backup_set_passphrase_title)).assertDoesNotExist()
    }

    @Test
    fun backingOutOfThePicker_isReported_soThePassphraseCanBeDropped() {
        pickerResult = null
        show()
        openDialog()
        type("test-pass-1", "test-pass-1")
        rule.onNodeWithText(text(R.string.backup_export_confirm)).performClick()
        rule.runOnIdle {
            assertEquals(listOf("passphrase:test-pass-1", "picker", "destination:null"), events)
        }
    }

    @Test
    fun shortOrMismatchedPassphrases_cannotReachThePicker() {
        show()
        openDialog()
        type("short", "short")
        rule.onNodeWithText(text(R.string.backup_export_confirm)).assertIsNotEnabled()
        type("-but-longer", "-different")
        rule.onNodeWithText(text(R.string.backup_export_confirm)).assertIsNotEnabled()
        rule.runOnIdle { assertTrue("nothing may have happened, got $events", events.isEmpty()) }
    }
}
