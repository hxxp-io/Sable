package com.hxxp.sable.data.health

import java.time.Instant

/**
 * The single abstraction over Health Connect (Tasks 6/7). Repositories and ViewModels depend ONLY on
 * this interface and the plain DTOs in [HealthConnectModels]; the real implementation
 * ([HealthConnectClientGateway]) is the one and only place that imports `androidx.health.connect.client`.
 * A fake implements this for deterministic unit tests where no HC provider exists.
 *
 * Everything is READ-ONLY and FOREGROUND-ONLY by design (CLAUDE.md §B.1): there is no write method and no
 * background-read path. Grants are revocable at any time, so implementations re-check permissions before
 * each read and simply return an empty list for a type that is not (or no longer) granted.
 */
interface HealthConnectGateway {

    /** Whether the Health Connect provider is usable on this device right now. */
    suspend fun availability(): HcAvailability

    /** Which of Sable's read types the user has currently granted (may be a subset, or empty). */
    suspend fun grantedReadTypes(): Set<HcType>

    /**
     * Read basal body-temperature records in [from]..[to]. Returns empty if BBT is not granted or the
     * provider is unavailable — never throws for those cases.
     */
    suspend fun readBasalBodyTemperatures(from: Instant, to: Instant): List<BbtReading>

    /**
     * Read sleep sessions in [from]..[to]. Returns empty if SLEEP is not granted or the provider is
     * unavailable.
     */
    suspend fun readSleepSessions(from: Instant, to: Instant): List<SleepReading>
}
