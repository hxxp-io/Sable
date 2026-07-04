package com.hxxp.sable.ui.tracker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Backs the daily-tracker logging surface (Tasks 2–4). Exposes the set of options selected for TODAY
 * and a single [onToggle] that flips one option (the repository enforces single- vs multi-select and
 * does the write atomically). No user-facing messages: the chip's selected state is the confirmation,
 * so logging stays quiet and low-friction (no snackbar per tap).
 */
class TrackerViewModel(
    private val repository: TrackerRepository,
    time: TimeProvider,
) : ViewModel() {

    /** "Today" captured once per ViewModel — adequate for a session, matching HomeViewModel. */
    private val today: Long = time.todayEpochDay()

    /** The options the user has selected today, across every category. */
    val selected: StateFlow<Set<TrackerOption>> =
        repository.observeSelectionsForDate(today).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptySet(),
        )

    fun onToggle(option: TrackerOption) = viewModelScope.launch {
        repository.toggle(today, option)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                TrackerViewModel(app.trackerRepository, app.timeProvider)
            }
        }
    }
}
