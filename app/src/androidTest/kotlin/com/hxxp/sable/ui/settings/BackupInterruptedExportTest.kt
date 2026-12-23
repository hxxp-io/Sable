package com.hxxp.sable.ui.settings

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.SableApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the user is told when a destination comes back but there is no passphrase to lock a backup with.
 * Which leftover files may be deleted is covered by EmptyDocumentTest. The destination here can't be
 * written, so even a regression could not put the device's real data in a file.
 */
@RunWith(AndroidJUnit4::class)
class BackupInterruptedExportTest {

    private val app = ApplicationProvider.getApplicationContext<SableApplication>()
    private val unwritable = Uri.parse("content://com.hxxp.sable.no.such.provider/backup.sable")

    private fun viewModelAfter(steps: SettingsViewModel.() -> Unit): SettingsViewModel {
        lateinit var viewModel: SettingsViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel = SettingsViewModel(app).apply(steps) }
        return viewModel
    }

    private fun SettingsViewModel.awaitFailure() = runBlocking {
        withTimeout(10_000) { backupPhase.first { it is BackupPhase.Failed } }
    }

    @Test
    fun aDestinationWithNoPassphrase_saysNothingWasSaved() {
        // As after Android killed Sable behind the picker.
        val viewModel = viewModelAfter { onExportDestination(unwritable) }
        assertEquals(BackupPhase.Failed(BackupError.EXPORT_INTERRUPTED), viewModel.awaitFailure())
    }

    @Test
    fun backingOutOfThePicker_showsNothing_andForgetsThePassphrase() {
        val viewModel = viewModelAfter {
            beginExport("test-pass-1")
            onExportDestination(null)
        }
        assertEquals(BackupPhase.Idle, viewModel.backupPhase.value)

        // EXPORT_FAILED here would mean the old passphrase was still held and used.
        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.onExportDestination(unwritable) }
        assertEquals(BackupPhase.Failed(BackupError.EXPORT_INTERRUPTED), viewModel.awaitFailure())
    }
}
