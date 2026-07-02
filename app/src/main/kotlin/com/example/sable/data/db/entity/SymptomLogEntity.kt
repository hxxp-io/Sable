package com.example.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A single daily symptom/mood observation with severity (CLAUDE.md §B.2, Tier 1 #3).
 *
 * PROSPECTIVE, WHOLE-CYCLE daily logging is the clinical standard for PMS/PMDD (SCIENCE §6);
 * this table is the substrate for that analysis. [severity] is stored as a plain Int so both the
 * general 1–4 scale and the DRSP 1–6 scale (dedicated PMDD tracker) fit without a schema change.
 * Range validation lives in the domain layer against ClinicalConstants.
 *
 * One severity per (date, symptom) → unique index. FK to [SymptomDefinitionEntity]; app policy is
 * to HIDE definitions rather than delete, but if a user explicitly deletes a symptom, CASCADE
 * removes its logs (a user-initiated choice, NOT an app-update data-loss path — Part F concerns updates).
 */
@Entity(
    tableName = "symptom_logs",
    foreignKeys = [
        ForeignKey(
            entity = SymptomDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["symptom_definition_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["log_date", "symptom_definition_id"], unique = true),
        Index(value = ["symptom_definition_id"]), // FK column must be indexed (Room requirement)
    ],
)
data class SymptomLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** The calendar day (epoch-day) this observation applies to. */
    @ColumnInfo(name = "log_date")
    val date: Long,

    /** FK → [SymptomDefinitionEntity.id]. */
    @ColumnInfo(name = "symptom_definition_id")
    val symptomDefinitionId: Long,

    /** Severity (Int). General scale 1–4; DRSP scale 1–6. Validated in the domain layer. */
    @ColumnInfo(name = "severity")
    val severity: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
