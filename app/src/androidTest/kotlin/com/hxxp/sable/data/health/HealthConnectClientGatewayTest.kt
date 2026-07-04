package com.hxxp.sable.data.health

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Exercises the REAL [HealthConnectClientGateway] on-device. The emulator/CI has no Health Connect
 * provider, so this mainly proves GRACEFUL DEGRADATION: availability resolves to a valid state without
 * crashing, and when the provider isn't available every read returns empty rather than throwing. The
 * actual record→DTO mapping is validated by the fake-driven repository tests and (before release) on a
 * Play-enabled Android 14+ image / Health Connect Toolbox.
 */
@RunWith(AndroidJUnit4::class)
class HealthConnectClientGatewayTest {

    private val gateway = HealthConnectClientGateway(
        appContext = ApplicationProvider.getApplicationContext(),
    )
    private val from = Instant.ofEpochSecond(0)
    private val to = Instant.ofEpochSecond(10_000_000_000)

    @Test
    fun availability_resolvesToAValidState_withoutCrashing() = runBlocking {
        val state = gateway.availability()
        assertTrue("availability must be one of the enum states", state in HcAvailability.entries)
    }

    @Test
    fun whenProviderUnavailable_gracefullyReturnsEmpty() = runBlocking {
        // Guard: this assertion path is meaningful only when HC is NOT usable (the emulator case).
        if (gateway.availability() == HcAvailability.AVAILABLE) return@runBlocking
        assertEquals(emptySet<HcType>(), gateway.grantedReadTypes())
        assertEquals(emptyList<BbtReading>(), gateway.readBasalBodyTemperatures(from, to))
        assertEquals(emptyList<SleepReading>(), gateway.readSleepSessions(from, to))
    }

    @Test
    fun whenAvailableButUngranted_readsReturnEmpty_noCrash() = runBlocking {
        // On a device WITH Health Connect but no grant yet, reads must still be safe (return empty).
        // Skips harmlessly where HC is absent.
        if (gateway.availability() != HcAvailability.AVAILABLE) return@runBlocking
        // With no permissions granted, grantedReadTypes is empty and reads are no-ops.
        if (gateway.grantedReadTypes().isEmpty()) {
            assertEquals(emptyList<BbtReading>(), gateway.readBasalBodyTemperatures(from, to))
            assertEquals(emptyList<SleepReading>(), gateway.readSleepSessions(from, to))
        }
    }
}
