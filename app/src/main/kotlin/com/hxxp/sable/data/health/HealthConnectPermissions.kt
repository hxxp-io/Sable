package com.hxxp.sable.data.health

import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalBodyTemperatureRecord
import androidx.health.connect.client.records.SleepSessionRecord

/**
 * The Health Connect READ permission strings + the Compose permission-request contract. Isolated here so
 * the UI can drive the OS grant flow (via `rememberLauncherForActivityResult`) without importing Health
 * Connect record types directly. READ-ONLY: only the two read permissions Sable needs, no write perms.
 */
object HealthConnectPermissions {

    /** The exact set Sable requests: read BBT + read sleep. */
    val READ: Set<String> = setOf(
        HealthPermission.getReadPermission(BasalBodyTemperatureRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
    )

    /** The ActivityResultContract for requesting [READ] via the Health Connect system UI. */
    fun requestContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()
}
