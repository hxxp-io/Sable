package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.AppearanceSettings
import com.hxxp.sable.data.db.dao.ProfileAvatarDao
import com.hxxp.sable.data.db.dao.UserProfileDao
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.TemperatureUnit
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.db.entity.WeightUnit
import com.hxxp.sable.data.time.TimeProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Reads/writes the user profile, appearance settings, and profile picture — all in the SQLCipher-
 * encrypted DB (Part E), all optional. Same design as [CycleRepositoryImpl]: DAOs are LAZY PROVIDERS
 * resolved only inside [io] (so the encrypted DB never opens on the main thread), and a single write
 * [Mutex] serialises the check-then-write "upsert" that preserves the profile's original created_at.
 */
class SettingsRepository(
    private val userProfileDaoProvider: () -> UserProfileDao,
    private val avatarDaoProvider: () -> ProfileAvatarDao,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    private val writeMutex = Mutex()

    // ── Reactive reads ──────────────────────────────────────────────────────
    fun observeProfile(): Flow<UserProfileEntity?> =
        flow { emitAll(userProfileDaoProvider().observe(UserProfileEntity.SINGLETON_ID)) }.flowOn(io)

    /** Lean appearance projection for the theming path (no avatar/PII loaded). */
    fun observeAppearance(): Flow<AppearanceSettings?> =
        flow { emitAll(userProfileDaoProvider().observeAppearance(UserProfileEntity.SINGLETON_ID)) }.flowOn(io)

    fun observeAvatar(): Flow<ProfileAvatarEntity?> =
        flow { emitAll(avatarDaoProvider().observe(ProfileAvatarEntity.SINGLETON_ID)) }.flowOn(io)

    // ── Profile fields ──────────────────────────────────────────────────────
    suspend fun setDisplayName(name: String?) = updateProfile { it.copy(displayName = name?.trim()?.ifBlank { null }) }
    suspend fun setBirthYear(year: Int?) = updateProfile { it.copy(birthYear = year) }
    suspend fun setContraceptionCode(code: Int?) = updateProfile { it.copy(contraceptionTypeCode = code) }
    suspend fun setWeightUnit(unit: WeightUnit) = updateProfile { it.copy(weightUnitCode = unit.code) }
    suspend fun setTemperatureUnit(unit: TemperatureUnit) = updateProfile { it.copy(tempUnitCode = unit.code) }

    /** Health Connect opt-in (Tasks 6/7). Off by default; the OS grant is a separate second opt-in. */
    suspend fun setHealthConnectEnabled(enabled: Boolean) =
        updateProfile { it.copy(healthConnectEnabled = if (enabled) 1 else 0) }

    // ── Appearance ──────────────────────────────────────────────────────────
    suspend fun setThemeId(themeId: String?) = updateProfile { it.copy(themeId = themeId) }
    suspend fun setDarkMode(pref: DarkModePref) = updateProfile { it.copy(darkModeCode = pref.code) }
    suspend fun setDynamicColor(enabled: Boolean) = updateProfile { it.copy(dynamicColorEnabled = if (enabled) 1 else 0) }

    // ── Avatar (separate table) ─────────────────────────────────────────────
    suspend fun setAvatar(image: ByteArray) = writeMutex.withLock {
        withContext(io) {
            avatarDaoProvider().upsert(ProfileAvatarEntity(image = image, updatedAt = time.nowEpochMillis()))
        }
    }

    suspend fun clearAvatar() = writeMutex.withLock {
        withContext(io) { avatarDaoProvider().deleteAll() }
    }

    /**
     * Get-or-create the singleton profile row, apply [transform], and persist — serialised so the
     * created_at of the original row is never clobbered (UserProfileDao insert is ABORT, not REPLACE).
     */
    private suspend fun updateProfile(transform: (UserProfileEntity) -> UserProfileEntity) =
        writeMutex.withLock {
            withContext(io) {
                val dao = userProfileDaoProvider()
                val now = time.nowEpochMillis()
                val existing = dao.get(UserProfileEntity.SINGLETON_ID)
                if (existing == null) {
                    dao.insert(transform(UserProfileEntity(createdAt = now, updatedAt = now)))
                } else {
                    dao.update(transform(existing).copy(updatedAt = now))
                }
            }
        }
}
