package com.hxxp.sable.ui.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import com.hxxp.sable.data.health.HcAvailability
import com.hxxp.sable.data.health.HcType
import com.hxxp.sable.data.health.HealthConnectGateway
import com.hxxp.sable.data.repository.BbtRepository
import com.hxxp.sable.data.repository.SettingsRepository
import com.hxxp.sable.data.repository.SleepRepository
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/** UI state for the Health Connect settings page (Tasks 6/7). */
data class HealthUiState(
    val enabled: Boolean,
    val availability: HcAvailability,
    val grantedTypes: Set<HcType>,
    val syncing: Boolean,
    val recentSleep: List<SleepSessionEntity>,
) {
    /** All requested types are granted. */
    val fullyGranted: Boolean get() = grantedTypes.containsAll(setOf(HcType.BBT, HcType.SLEEP))

    /** The effective read gate: opted in AND provider available AND at least one type granted. */
    val canSync: Boolean get() = enabled && availability == HcAvailability.AVAILABLE && grantedTypes.isNotEmpty()
}

/** One-off outcomes surfaced as (discreet) snackbars. */
sealed interface HealthMessage {
    data class Synced(val bbt: Int, val sleep: Int) : HealthMessage
    data object Purged : HealthMessage
}

class HealthViewModel(
    private val settings: SettingsRepository,
    private val gateway: HealthConnectGateway,
    private val bbtRepository: BbtRepository,
    private val sleepRepository: SleepRepository,
    private val time: TimeProvider,
) : ViewModel() {

    private data class Probe(
        val availability: HcAvailability = HcAvailability.UNAVAILABLE,
        val granted: Set<HcType> = emptySet(),
        val syncing: Boolean = false,
    )

    private val probe = MutableStateFlow(Probe())

    private val messageChannel = Channel<HealthMessage>(Channel.BUFFERED)
    val messages: Flow<HealthMessage> = messageChannel.receiveAsFlow()

    val uiState: StateFlow<HealthUiState> =
        combine(settings.observeProfile(), sleepRepository.observeAll(), probe) { profile, sleep, p ->
            HealthUiState(
                enabled = profile?.healthConnectEnabled == 1,
                availability = p.availability,
                grantedTypes = p.granted,
                syncing = p.syncing,
                recentSleep = sleep.sortedByDescending { it.startAt }.take(RECENT_SLEEP_COUNT),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = HealthUiState(false, HcAvailability.UNAVAILABLE, emptySet(), false, emptyList()),
        )

    init {
        refreshAvailability()
    }

    /** Re-query provider availability + which read permissions are currently granted (call on resume / after the OS dialog). */
    fun refreshAvailability() = viewModelScope.launch {
        val availability = gateway.availability()
        val granted = if (availability == HcAvailability.AVAILABLE) gateway.grantedReadTypes() else emptySet()
        probe.update { it.copy(availability = availability, granted = granted) }
    }

    fun setEnabled(enabled: Boolean) = viewModelScope.launch {
        settings.setHealthConnectEnabled(enabled)
        if (enabled) refreshAvailability()
    }

    /**
     * Foreground ingest for BBT + sleep over the recent window. Enforces the DOUBLE opt-in: the app flag
     * ([HealthUiState.enabled]) AND the OS grant (checked inside the repositories). No-op otherwise.
     */
    fun sync() = viewModelScope.launch {
        if (!uiState.value.enabled) return@launch
        probe.update { it.copy(syncing = true) }
        val to = Instant.ofEpochMilli(time.nowEpochMillis())
        val from = to.minus(Duration.ofDays(SYNC_WINDOW_DAYS))
        val bbt = bbtRepository.syncFromHealthConnect(from, to)
        val sleep = sleepRepository.syncFromHealthConnect(from, to)
        probe.update { it.copy(syncing = false) }
        messageChannel.send(HealthMessage.Synced(bbt, sleep))
    }

    /** Honest opt-out: remove only the Health-Connect-sourced rows (manual temperatures are kept). */
    fun purge() = viewModelScope.launch {
        bbtRepository.purgeHealthConnect()
        sleepRepository.purgeHealthConnect()
        messageChannel.send(HealthMessage.Purged)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val RECENT_SLEEP_COUNT = 7
        private const val SYNC_WINDOW_DAYS = 90L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as SableApplication
                HealthViewModel(
                    settings = app.settingsRepository,
                    gateway = app.healthConnectGateway,
                    bbtRepository = app.bbtRepository,
                    sleepRepository = app.sleepRepository,
                    time = app.timeProvider,
                )
            }
        }
    }
}
