package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data access for the customizable symptom catalog and daily symptom logs.
 *
 * Combined into one DAO because the two entities are tightly related (definition + its logs).
 * App policy prefers HIDE over delete for definitions to preserve history; [deleteDefinition] is
 * a user-initiated true-delete that CASCADEs to logs (see SymptomLogEntity docs).
 */
@Dao
interface SymptomDao {

    // ── Definitions ──────────────────────────────────────────────────────────
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDefinition(definition: SymptomDefinitionEntity): Long

    @Update
    suspend fun updateDefinition(definition: SymptomDefinitionEntity)

    @Delete
    suspend fun deleteDefinition(definition: SymptomDefinitionEntity)

    @Query("SELECT * FROM symptom_definitions ORDER BY sort_order ASC")
    fun observeAllDefinitions(): Flow<List<SymptomDefinitionEntity>>

    @Query("SELECT * FROM symptom_definitions WHERE is_hidden = 0 ORDER BY sort_order ASC")
    fun observeVisibleDefinitions(): Flow<List<SymptomDefinitionEntity>>

    @Query("SELECT * FROM symptom_definitions ORDER BY sort_order ASC")
    suspend fun getAllDefinitions(): List<SymptomDefinitionEntity>

    /**
     * Bulk insert definitions PRESERVING ids (backup restore). Must run BEFORE [insertAllLogs] in the
     * same transaction so the logs' foreign key (symptom_definition_id) resolves.
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllDefinitions(definitions: List<SymptomDefinitionEntity>)

    @Query("SELECT * FROM symptom_definitions WHERE id = :id")
    suspend fun getDefinitionById(id: Long): SymptomDefinitionEntity?

    @Query("SELECT COUNT(*) FROM symptom_definitions")
    suspend fun countDefinitions(): Int

    // ── Logs ─────────────────────────────────────────────────────────────────
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLog(log: SymptomLogEntity): Long

    @Update
    suspend fun updateLog(log: SymptomLogEntity)

    @Delete
    suspend fun deleteLog(log: SymptomLogEntity)

    @Query("SELECT * FROM symptom_logs WHERE log_date = :epochDay ORDER BY symptom_definition_id ASC")
    suspend fun getLogsForDate(epochDay: Long): List<SymptomLogEntity>

    @Query("SELECT * FROM symptom_logs WHERE log_date = :epochDay ORDER BY symptom_definition_id ASC")
    fun observeLogsForDate(epochDay: Long): Flow<List<SymptomLogEntity>>

    @Query(
        "SELECT * FROM symptom_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay " +
            "ORDER BY log_date ASC",
    )
    suspend fun getLogsBetween(fromEpochDay: Long, toEpochDay: Long): List<SymptomLogEntity>

    /** One-shot read of every symptom log (backup export). */
    @Query("SELECT * FROM symptom_logs ORDER BY log_date ASC")
    suspend fun getAllLogs(): List<SymptomLogEntity>

    /** Bulk insert logs preserving ids (backup restore; run AFTER [insertAllDefinitions] for the FK). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllLogs(logs: List<SymptomLogEntity>)

    // ── True-delete support (CLAUDE.md §B.4) ─────────────────────────────────
    @Query("DELETE FROM symptom_logs")
    suspend fun deleteAllLogs()

    @Query("DELETE FROM symptom_definitions")
    suspend fun deleteAllDefinitions()
}
