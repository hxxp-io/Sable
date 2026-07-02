package com.example.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A customizable symptom or mood entry the user can log daily (CLAUDE.md §B.2, Tier 1 #3).
 *
 * This is the CATALOG of what can be logged; actual daily entries live in [SymptomLogEntity].
 * Supports add / hide / rename (Phase 4.2). We HIDE ([isHidden]) rather than delete defaults so
 * historical [SymptomLogEntity] rows keep a valid reference and the user's history is preserved.
 *
 * [categoryCode] persists the stable code of [SymptomCategory].
 */
@Entity(
    tableName = "symptom_definitions",
    indices = [Index(value = ["sort_order"])],
)
data class SymptomDefinitionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** Display name, e.g. "Cramps". User-renameable. */
    @ColumnInfo(name = "name")
    val name: String,

    /** Stable code of [SymptomCategory] (PHYSICAL / MOOD). */
    @ColumnInfo(name = "category_code")
    val categoryCode: Int,

    /** True for symptoms shipped as defaults; false for user-created ones. */
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean,

    /** True if the user has hidden this symptom from the quick-log surface (history preserved). */
    @ColumnInfo(name = "is_hidden")
    val isHidden: Boolean = false,

    /** Ordering in the picker. Lower = earlier. */
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
