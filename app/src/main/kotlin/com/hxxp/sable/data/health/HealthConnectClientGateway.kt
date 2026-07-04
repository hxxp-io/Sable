package com.hxxp.sable.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalBodyTemperatureRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * The ONE and only real [HealthConnectGateway] — the single file that imports
 * `androidx.health.connect.client.*`. Everything above this (repositories, ViewModels) sees only the
 * plain DTOs, so the rest of the app never depends on Health Connect and stays testable with a fake.
 *
 * READ-ONLY, FOREGROUND-ONLY (CLAUDE.md §B.1): there is no write call and no background-read path. Every
 * read re-checks the grant and catches [SecurityException] (grants are revocable), returning an empty
 * list rather than crashing. The client talks to the on-device provider over local IPC — no network.
 */
class HealthConnectClientGateway(
    private val appContext: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    // Resolved per-call so a mid-session timezone change is honoured (only affects records that lack
    // their own zone offset, which is rare — most HC BBT records carry one).
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : HealthConnectGateway {

    private val bbtPermission = HealthPermission.getReadPermission(BasalBodyTemperatureRecord::class)
    private val sleepPermission = HealthPermission.getReadPermission(SleepSessionRecord::class)

    override suspend fun availability(): HcAvailability = when (HealthConnectClient.getSdkStatus(appContext)) {
        HealthConnectClient.SDK_AVAILABLE -> HcAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcAvailability.PROVIDER_UPDATE_REQUIRED
        else -> HcAvailability.UNAVAILABLE // SDK_UNAVAILABLE
    }

    override suspend fun grantedReadTypes(): Set<HcType> = withContext(io) {
        if (availability() != HcAvailability.AVAILABLE) return@withContext emptySet()
        val granted = try {
            client().permissionController.getGrantedPermissions()
        } catch (e: CancellationException) {
            throw e // never swallow coroutine cancellation
        } catch (e: Exception) {
            return@withContext emptySet()
        }
        buildSet {
            if (bbtPermission in granted) add(HcType.BBT)
            if (sleepPermission in granted) add(HcType.SLEEP)
        }
    }

    override suspend fun readBasalBodyTemperatures(from: Instant, to: Instant): List<BbtReading> =
        withContext(io) {
            if (HcType.BBT !in grantedReadTypes()) return@withContext emptyList()
            try {
                readAllPages(BasalBodyTemperatureRecord::class, from, to).map { it.toReading() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Grant revoked mid-read, or a provider error (RemoteException/IllegalState/IO, e.g. HC
                // updating): degrade gracefully so a foreground sync never crashes. No PII is logged.
                emptyList()
            }
        }

    override suspend fun readSleepSessions(from: Instant, to: Instant): List<SleepReading> =
        withContext(io) {
            if (HcType.SLEEP !in grantedReadTypes()) return@withContext emptyList()
            try {
                readAllPages(SleepSessionRecord::class, from, to).map { it.toReading() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

    private fun client(): HealthConnectClient = HealthConnectClient.getOrCreate(appContext)

    /** Read every page for [type] in the window (Health Connect caps a page at 1000 records). */
    private suspend fun <T : Record> readAllPages(type: KClass<T>, from: Instant, to: Instant): List<T> {
        val hc = client()
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val response = hc.readRecords(
                ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = TimeRangeFilter.between(from, to),
                    pageToken = token,
                ),
            )
            out += response.records
            token = response.pageToken
        } while (token != null)
        return out
    }

    private fun BasalBodyTemperatureRecord.toReading(): BbtReading {
        // The reading's own zone offset is the authoritative local context; fall back to the device zone.
        val localDate = zoneOffset?.let { time.atOffset(it).toLocalDate() }
            ?: time.atZone(zoneProvider()).toLocalDate()
        return BbtReading(
            hcRecordId = metadata.id,
            dayEpochDay = localDate.toEpochDay(),
            temperatureMilliC = Math.round(temperature.inCelsius * 1000.0).toInt(),
            measuredAtEpochMillis = time.toEpochMilli(),
            measurementLocationCode = measurementLocation,
        )
    }

    private fun SleepSessionRecord.toReading(): SleepReading {
        // Bucket differentiated stages; leave buckets null if the provider reported no differentiated stages.
        val differentiated = stages.filter { it.stage in DIFFERENTIATED_STAGES }
        val hasStages = differentiated.isNotEmpty()
        fun bucket(vararg types: Int): Long? =
            if (!hasStages) null else stages.filter { it.stage in types }.sumOf { it.durationSeconds() }
        return SleepReading(
            hcRecordId = metadata.id,
            startEpochSecond = startTime.epochSecond,
            endEpochSecond = endTime.epochSecond,
            durationSeconds = endTime.epochSecond - startTime.epochSecond,
            startZoneOffsetSeconds = startZoneOffset?.totalSeconds,
            endZoneOffsetSeconds = endZoneOffset?.totalSeconds,
            awakeSeconds = bucket(
                SleepSessionRecord.STAGE_TYPE_AWAKE,
                SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
            ),
            lightSeconds = bucket(SleepSessionRecord.STAGE_TYPE_LIGHT),
            deepSeconds = bucket(SleepSessionRecord.STAGE_TYPE_DEEP),
            remSeconds = bucket(SleepSessionRecord.STAGE_TYPE_REM),
        )
    }

    private fun SleepSessionRecord.Stage.durationSeconds(): Long = endTime.epochSecond - startTime.epochSecond

    private companion object {
        /** Stage types that represent a differentiated (known) stage — undifferentiated SLEEPING/UNKNOWN excluded. */
        val DIFFERENTIATED_STAGES = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
            SleepSessionRecord.STAGE_TYPE_LIGHT,
            SleepSessionRecord.STAGE_TYPE_DEEP,
            SleepSessionRecord.STAGE_TYPE_REM,
        )
    }
}
