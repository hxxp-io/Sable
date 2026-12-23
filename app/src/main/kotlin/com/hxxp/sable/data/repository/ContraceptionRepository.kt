package com.hxxp.sable.data.repository

import androidx.room.withTransaction
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.contraception.ContraceptionDateRules
import com.hxxp.sable.domain.contraception.ContraceptionDateRules.Verdict
import com.hxxp.sable.domain.contraception.ContraceptionUse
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
 * Birth control history. Every write is checked against [ContraceptionDateRules] in the same transaction, so
 * two methods can never cover the same day. Like the other repositories it opens the encrypted database only
 * inside [io].
 */
class ContraceptionRepository(
    private val databaseProvider: () -> SableDatabase,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /** Keeps a write and its profile copy together when two arrive at once. */
    private val writes = Mutex()

    fun observeUses(): Flow<List<ContraceptionUseEntity>> =
        flow { emitAll(databaseProvider().contraceptionDao().observeAll()) }.flowOn(io)

    /**
     * Add ([ContraceptionUse.id] 0) or change a method. Adding one that is still in use ends the previous one
     * the day before, except that an injection keeps working after the day it was given: [lastInjection] says
     * when that was. A method that ended the day this one starts was a same-day switch, so it gives up that day.
     * Anything but [Verdict.OK] means nothing was written.
     */
    suspend fun save(use: ContraceptionUse, lastInjection: Long? = null): Verdict = withContext(io) { writes.withLock {
        val db = databaseProvider()
        val dao = db.contraceptionDao()
        val now = time.nowEpochMillis()
        val verdict = db.withTransaction {
            val rows = dao.getAll()
            val others = rows.filter { it.id != use.id }.mapNotNull(ContraceptionUse::from)
            val replaced = others.firstOrNull { it.endEpochDay == null }.takeIf { use.id == 0L && use.endEpochDay == null }
            val replacedEnd = replaced?.let { old ->
                val start = use.startEpochDay ?: return@withTransaction Verdict.NEEDS_START
                if (old.method == ContraceptionType.INJECTION) {
                    val last = lastInjection ?: return@withTransaction Verdict.NEEDS_LAST_INJECTION
                    if (old.startEpochDay != null && last < old.startEpochDay) return@withTransaction Verdict.END_BEFORE_START
                    last
                } else {
                    ContraceptionDateRules.endWhenReplacedOn(old, start) ?: return@withTransaction Verdict.OVERLAPS_ANOTHER
                }
            }
            val othersAfter = others.map {
                when {
                    it.id == replaced?.id -> it.copy(endEpochDay = replacedEnd)
                    ContraceptionDateRules.handsOverOn(it, use.startEpochDay) -> it.copy(endEpochDay = it.endEpochDay!! - 1)
                    else -> it
                }
            }
            val end = if (ContraceptionDateRules.givesUpLastDay(use, others)) use.endEpochDay!! - 1 else use.endEpochDay
            val result = ContraceptionDateRules.validate(use.startEpochDay, end, othersAfter, time.todayEpochDay())
            if (result != Verdict.OK) return@withTransaction result

            (othersAfter - others.toSet()).forEach { changed ->
                dao.update(rows.first { it.id == changed.id }.copy(endDate = changed.endEpochDay, updatedAt = now))
            }
            val row = ContraceptionUseEntity(
                id = use.id,
                methodCode = use.method.code,
                scheduleCode = use.schedule?.code.takeIf { use.method.hasPackSchedule },
                startDate = use.startEpochDay,
                endDate = end,
                createdAt = rows.firstOrNull { it.id == use.id }?.createdAt ?: now,
                updatedAt = now,
            )
            if (use.id == 0L) dao.insert(row) else dao.update(row)
            Verdict.OK
        }
        if (verdict == Verdict.OK) copyCurrentToProfile()
        verdict
    } }

    suspend fun delete(id: Long) = withContext(io) {
        writes.withLock {
            databaseProvider().contraceptionDao().delete(id)
            copyCurrentToProfile()
        }
    }

    /** The user says they use nothing, which is different from never having answered. */
    suspend fun setNone() = settings.setContraceptionCode(ContraceptionType.NONE.code)

    /** The profile column is a copy (see UserProfileEntity); nothing is calculated from it. */
    private suspend fun copyCurrentToProfile() {
        val rows = databaseProvider().contraceptionDao().getAll()
        val current = rows.lastOrNull { it.endDate == null }
        // Deleting the only entry goes back to "never answered": it may have been a slip.
        settings.setContraceptionCode(current?.methodCode ?: ContraceptionType.NONE.code.takeIf { rows.isNotEmpty() })
    }
}
