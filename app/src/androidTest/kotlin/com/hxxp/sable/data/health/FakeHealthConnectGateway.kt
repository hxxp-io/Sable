package com.hxxp.sable.data.health

import java.time.Instant

/**
 * A deterministic, no-Android [HealthConnectGateway] for tests. Drives every repository branch
 * (availability, partial/denied grants, canned readings, dedup, merge precedence) without a real Health
 * Connect provider — which the emulator/CI lacks. The time-range args are ignored (canned data).
 */
class FakeHealthConnectGateway(
    var availabilityState: HcAvailability = HcAvailability.AVAILABLE,
    var granted: Set<HcType> = setOf(HcType.BBT, HcType.SLEEP),
    var bbtReadings: List<BbtReading> = emptyList(),
    var sleepReadings: List<SleepReading> = emptyList(),
) : HealthConnectGateway {

    override suspend fun availability(): HcAvailability = availabilityState

    override suspend fun grantedReadTypes(): Set<HcType> =
        if (availabilityState == HcAvailability.AVAILABLE) granted else emptySet()

    override suspend fun readBasalBodyTemperatures(from: Instant, to: Instant): List<BbtReading> =
        if (HcType.BBT in grantedReadTypes()) bbtReadings else emptyList()

    override suspend fun readSleepSessions(from: Instant, to: Instant): List<SleepReading> =
        if (HcType.SLEEP in grantedReadTypes()) sleepReadings else emptyList()
}
