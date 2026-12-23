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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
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
    private val time: TimeProvider,
) : ViewModel() {

    /**
     * "Today", re-read from the clock on EVERY access.
     *
     * It used to be captured once when the ViewModel was constructed. ViewModels outlive the screen:
     * open Sable at 23:50, background it, come back at 00:20 with no process death (the common case)
     * and every write still landed on YESTERDAY - including "period started today", the cycle anchor
     * that every downstream calculation derives from, with no in-app affordance to notice or correct
     * it. A getter costs one LocalDate.now() per read and removes the whole class of bug.
     */
    private val today: Long get() = time.todayEpochDay()

    /** See HomeViewModel.todayFlow: the query binds a day, so the getter alone would not re-derive it. */
    private val todayFlow: Flow<Long> = flow { emit(time.todayEpochDay()) }

    /** The options the user has selected today, across every category. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val selected: StateFlow<Set<TrackerOption>> =
        todayFlow.flatMapLatest { repository.observeSelectionsForDate(it) }.stateIn(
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
