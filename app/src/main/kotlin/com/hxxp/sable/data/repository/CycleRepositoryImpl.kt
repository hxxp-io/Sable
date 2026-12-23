package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.dao.FlowLogDao
import com.hxxp.sable.data.db.dao.PeriodDao
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.cycle.PeriodDateRules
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
 * Room-backed [CycleRepository].
 *
 * THREADING (Part E / SableApplication): the DAOs are supplied as LAZY PROVIDERS rather than resolved
 * instances, and every provider is invoked only inside an [io] context (a `withContext(io)` block or a
 * `flow { … }.flowOn(io)` builder). Resolving a DAO touches [com.hxxp.sable.data.db.SableDatabase],
 * whose factory force-opens the encrypted SQLCipher DB — so deferring the provider call to [io]
 * guarantees the DB never opens on the main thread. Passing providers (not instances) also keeps this
 * class unit-testable with fake DAOs.
 */
class CycleRepositoryImpl(
    private val periodDaoProvider: () -> PeriodDao,
    private val flowLogDaoProvider: () -> FlowLogDao,
    private val time: TimeProvider,
    /**
     * Wraps multi-row writes in one DB transaction - Room's in production (see [TransactionRunner]).
     * Deliberately has NO default: a construction site that forgot it would silently lose atomicity.
     */
    private val transactions: TransactionRunner,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : CycleRepository {

    /**
     * Serialises ALL mutations. Every write does a check-then-write (e.g. "does a period already
     * start on this day?" then insert), and the DAOs insert with OnConflictStrategy.ABORT against a
     * unique index. Without serialisation, two rapid taps (e.g. two flow chips, or a double-tapped
     * CTA) race: both read "no row", both insert, the second hits the unique index and throws an
     * uncaught SQLiteConstraintException → crash. This repository is an app singleton, so a single
     * Mutex closes that time-of-check/time-of-use window app-wide. Reads are lock-free.
     */
    private val writeMutex = Mutex()

    override fun observePeriods(): Flow<List<PeriodEntity>> =
        flow { emitAll(periodDaoProvider().observeAllOrderedByStart()) }.flowOn(io)

    override fun observeMostRecentPeriod(): Flow<PeriodEntity?> =
        flow { emitAll(periodDaoProvider().observeMostRecent()) }.flowOn(io)

    override fun observeFlowLogs(): Flow<List<FlowLogEntity>> =
        flow { emitAll(flowLogDaoProvider().observeAll()) }.flowOn(io)

    override fun observeFlowForDate(epochDay: Long): Flow<FlowLogEntity?> =
        flow { emitAll(flowLogDaoProvider().observeForDate(epochDay)) }.flowOn(io)

    override suspend fun flowForDate(epochDay: Long): FlowLogEntity? =
        withContext(io) { flowLogDaoProvider().getForDate(epochDay) }

    override suspend fun periodStartingOn(epochDay: Long): PeriodEntity? =
        withContext(io) { periodDaoProvider().getStartingBetween(epochDay, epochDay).firstOrNull() }

    override suspend fun logPeriodStart(startEpochDay: Long): LogPeriodResult =
        writeMutex.withLock {
            withContext(io) {
                val dao = periodDaoProvider()
                val existing = dao.getStartingBetween(startEpochDay, startEpochDay).firstOrNull()
                val covering = if (existing == null) {
                    PeriodDateRules.periodCovering(startEpochDay, dao.getAllOrderedByStart(), time.todayEpochDay())
                } else {
                    null
                }
                if (existing != null) {
                    LogPeriodResult.AlreadyExists(existing.id)
                } else if (covering != null) {
                    LogPeriodResult.InsideExistingPeriod(covering.id, covering.startDate)
                } else {
                    val now = time.nowEpochMillis()
                    val id = dao.insert(
                        PeriodEntity(startDate = startEpochDay, endDate = null, createdAt = now, updatedAt = now),
                    )
                    LogPeriodResult.Inserted(id)
                }
            }
        }

    override suspend fun setPeriodEnd(periodId: Long, endEpochDay: Long): SetEndResult =
        writeMutex.withLock {
            withContext(io) {
                val dao = periodDaoProvider()
                val period = dao.getById(periodId) ?: return@withContext SetEndResult.NotFound
                if (endEpochDay < period.startDate) return@withContext SetEndResult.EndBeforeStart
                // A bleed cannot still be running once the NEXT period has started. Refusing here is
                // what stops a forgotten open period being closed months later into a multi-month
                // "bleed" that would then pollute the duration chart, the typical-duration median and
                // the prolonged-bleeding flag.
                // minOrNull, not firstOrNull: we need the NEAREST following start. The DAO's ORDER BY
                // makes those coincide in production, but relying on the caller's ordering for a
                // correctness bound is exactly the kind of implicit coupling that breaks silently.
                val allPeriods = dao.getAllOrderedByStart()
                val nextStart = allPeriods
                    .map { it.startDate }
                    .filter { it > period.startDate }
                    .minOrNull()
                if (nextStart != null && endEpochDay >= nextStart) {
                    return@withContext SetEndResult.EndAfterNextPeriod
                }
                // Ending an open period before the last day the calendar paints for it gives those days
                // up: clear their flow with the end, as a date edit does (see updatePeriodDates).
                val vacated = PeriodDateRules.vacatedDays(
                    period, period.startDate, endEpochDay, allPeriods, time.todayEpochDay(),
                )
                transactions.run {
                    dao.update(period.copy(endDate = endEpochDay, updatedAt = time.nowEpochMillis()))
                    if (vacated.isNotEmpty()) {
                        val flowDao = flowLogDaoProvider()
                        vacated.forEach { days -> flowDao.deleteBetween(days.first, days.last) }
                    }
                }
                SetEndResult.Updated
            }
        }

    override suspend fun updatePeriodDates(
        periodId: Long,
        startEpochDay: Long,
        endEpochDay: Long?,
    ): UpdatePeriodResult =
        writeMutex.withLock {
            withContext(io) {
                val dao = periodDaoProvider()
                val period = dao.getById(periodId) ?: return@withContext UpdatePeriodResult.NotFound
                if (period.startDate == startEpochDay && period.endDate == endEpochDay) {
                    return@withContext UpdatePeriodResult.Updated // nothing to change; don't touch updatedAt
                }
                val allPeriods = dao.getAllOrderedByStart()
                val today = time.todayEpochDay() // read once: validation and cleanup must agree on it
                val verdict = PeriodDateRules.validate(
                    period = period,
                    newStartEpochDay = startEpochDay,
                    newEndEpochDay = endEpochDay,
                    allPeriods = allPeriods,
                    todayEpochDay = today,
                )
                if (verdict != PeriodDateRules.Verdict.OK) return@withContext UpdatePeriodResult.Rejected(verdict)
                val vacated = PeriodDateRules.vacatedDays(period, startEpochDay, endEpochDay, allPeriods, today)
                // One transaction: the new dates and the flow cleanup land together or not at all, so
                // no screen ever shows the period moved with its old flow still on the given-up days.
                transactions.run {
                    // Same row, same id: an UPDATE, so the unique start_date index can't collide — the
                    // rules keep the new start strictly between the neighbours' starts.
                    dao.update(
                        period.copy(startDate = startEpochDay, endDate = endEpochDay, updatedAt = time.nowEpochMillis()),
                    )
                    if (vacated.isNotEmpty()) {
                        val flowDao = flowLogDaoProvider()
                        vacated.forEach { days -> flowDao.deleteBetween(days.first, days.last) }
                    }
                }
                UpdatePeriodResult.Updated
            }
        }

    override suspend fun clearPeriodEnd(periodId: Long): Unit =
        writeMutex.withLock {
            withContext(io) {
                val dao = periodDaoProvider()
                val period = dao.getById(periodId) ?: return@withContext
                dao.update(period.copy(endDate = null, updatedAt = time.nowEpochMillis()))
            }
        }

    override suspend fun removePeriodStartingOn(epochDay: Long): Unit =
        writeMutex.withLock {
            withContext(io) {
                val dao = periodDaoProvider()
                val period = dao.getStartingBetween(epochDay, epochDay).firstOrNull()
                if (period != null) dao.delete(period)
            }
        }

    override suspend fun setFlow(epochDay: Long, intensityCode: Int) {
        writeMutex.withLock {
            withContext(io) {
                val dao = flowLogDaoProvider()
                val now = time.nowEpochMillis()
                val existing = dao.getForDate(epochDay)
                if (existing != null) {
                    // Intensity only — logged detail (clots/products/flooding) must survive a re-tap.
                    dao.update(existing.copy(intensityCode = intensityCode, updatedAt = now))
                } else {
                    dao.insert(
                        FlowLogEntity(
                            date = epochDay,
                            intensityCode = intensityCode,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
        }
    }

    override suspend fun setFlowDetail(
        epochDay: Long,
        clotSizeCode: Int?,
        productTypeCode: Int?,
        productCount: Int?,
        floodingCount: Int?,
    ) {
        writeMutex.withLock {
            withContext(io) {
                val dao = flowLogDaoProvider()
                val existing = dao.getForDate(epochDay) ?: return@withContext // detail needs an intensity
                dao.update(
                    existing.copy(
                        clotSizeCode = clotSizeCode,
                        productTypeCode = productTypeCode,
                        productCount = productCount,
                        floodingCount = floodingCount,
                        updatedAt = time.nowEpochMillis(),
                    ),
                )
            }
        }
    }

    override suspend fun clearFlow(epochDay: Long): Unit =
        writeMutex.withLock {
            withContext(io) {
                val dao = flowLogDaoProvider()
                val existing = dao.getForDate(epochDay)
                if (existing != null) dao.delete(existing)
            }
        }
}
