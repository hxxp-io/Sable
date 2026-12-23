package com.hxxp.sable.data.repository

import androidx.room.withTransaction
import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.time.TimeProvider
import com.hxxp.sable.domain.tracker.SymptomPatternEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Everything logged in the tracker, keyed by day.
 *
 * @property filledInLaterDays days with a mood, symptom or digestion entry added more than
 *   [ClinicalConstants.SYMPTOM_PATTERN_MAX_LOG_DELAY_DAYS] days afterwards, i.e. from memory.
 */
data class TrackerHistory(
    val selectionsByDay: Map<Long, Set<TrackerOption>>,
    val filledInLaterDays: Set<Long>,
)

/**
 * The gateway for the unified daily tracker (Tasks 2–4): mood, discharge, sex-drive, symptoms,
 * digestion, stool, sexual-activity, pregnancy/ovulation tests, activities, and fitness. Everything is
 * stored as stable code pairs in the SQLCipher-encrypted `tracker_logs` table (Part E); this class
 * maps to/from the type-safe [TrackerOption] domain and enforces single- vs multi-select semantics.
 *
 * DESIGN (matches [com.hxxp.sable.data.backup.BackupRepository]): captures the DB as a lazy provider,
 * so the encrypted DB opens only inside [io] — never on the main thread. Toggling is done inside a
 * Room transaction so a single-select "replace" (clear the group, set the new option) is ATOMIC — an
 * observer never sees a torn intermediate state, and two rapid taps can't interleave into a bad state.
 *
 * FORWARD-COMPAT: reads resolve stored codes via [TrackerOption.fromCodes] and silently drop codes this
 * build doesn't recognise (a newer export opened on an older build), never crashing (Part F spirit).
 */
class TrackerRepository(
    private val databaseProvider: () -> SableDatabase,
    private val time: TimeProvider,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /** The set of options the user has selected on [epochDay], across every category. Reactive. */
    fun observeSelectionsForDate(epochDay: Long): Flow<Set<TrackerOption>> =
        flow { emitAll(databaseProvider().trackerDao().observeForDate(epochDay)) }
            .map { rows -> rows.toOptions() }
            .flowOn(io)

    /** Everything the user has selected, keyed by day (days with nothing logged are absent). Reactive. */
    fun observeSelectionsByDay(): Flow<Map<Long, Set<TrackerOption>>> =
        flow { emitAll(databaseProvider().trackerDao().observeAll()) }
            .map { rows -> rows.toSelectionsByDay() }
            .flowOn(io)

    /** [observeSelectionsByDay] plus which days were filled in from memory. Reactive. */
    fun observeHistory(): Flow<TrackerHistory> =
        flow { emitAll(databaseProvider().trackerDao().observeAll()) }
            .map { rows ->
                val checkInCodes = SymptomPatternEngine.CHECK_IN_CATEGORIES.map { it.code }
                TrackerHistory(
                    selectionsByDay = rows.toSelectionsByDay(),
                    filledInLaterDays = rows.filter {
                        it.categoryCode in checkInCodes &&
                            time.epochDayOf(it.createdAt) - it.date >
                            ClinicalConstants.SYMPTOM_PATTERN_MAX_LOG_DELAY_DAYS
                    }.mapTo(HashSet()) { it.date },
                )
            }
            .flowOn(io)

    /** Every day [option] was logged. Reactive. */
    fun observeDaysWith(option: TrackerOption): Flow<Set<Long>> =
        flow { emitAll(databaseProvider().trackerDao().observeDaysWith(option.category.code, option.code)) }
            .map { it.toSet() }
            .flowOn(io)

    /** One-shot read of the options selected on [epochDay]. */
    suspend fun getSelectionsForDate(epochDay: Long): Set<TrackerOption> = withContext(io) {
        databaseProvider().trackerDao().getForDate(epochDay).toOptions()
    }

    /**
     * Toggle [option] for [epochDay].
     *  • Multi-select category: flips just this option on/off.
     *  • Single-select category: selecting an option replaces any other in that category; tapping the
     *    already-selected option clears it (so a "radio" group can also be emptied).
     * Runs in one transaction so the single-select replace is atomic.
     */
    suspend fun toggle(epochDay: Long, option: TrackerOption) = withContext(io) {
        val db = databaseProvider()
        val dao = db.trackerDao()
        val now = time.nowEpochMillis()
        val category = option.category
        db.withTransaction {
            val inCategory = dao.getForDate(epochDay).filter { it.categoryCode == category.code }
            val alreadySelected = inCategory.any { it.optionCode == option.code }
            if (category.singleSelect) {
                // Clear the whole radio group first, then set the tapped option (unless it was the
                // one already on, in which case the clear alone leaves the group empty → toggled off).
                dao.deleteCategoryForDate(epochDay, category.code)
                if (!alreadySelected) dao.insert(newRow(epochDay, option, now))
            } else {
                if (alreadySelected) dao.deleteOption(epochDay, category.code, option.code)
                else dao.insert(newRow(epochDay, option, now))
            }
        }
    }

    /** Remove every selection in [category] for [epochDay] (e.g. a "clear" affordance). */
    suspend fun clearCategory(epochDay: Long, category: TrackerCategory) = withContext(io) {
        databaseProvider().trackerDao().deleteCategoryForDate(epochDay, category.code)
    }

    private fun newRow(epochDay: Long, option: TrackerOption, now: Long) = TrackerLogEntity(
        date = epochDay,
        categoryCode = option.category.code,
        optionCode = option.code,
        createdAt = now,
        updatedAt = now,
    )

    private fun List<TrackerLogEntity>.toSelectionsByDay(): Map<Long, Set<TrackerOption>> =
        groupBy { it.date }.mapValues { (_, day) -> day.toOptions() }.filterValues { it.isNotEmpty() }

    private fun List<TrackerLogEntity>.toOptions(): Set<TrackerOption> =
        mapNotNull { TrackerOption.fromCodes(it.categoryCode, it.optionCode) }.toSet()
}
