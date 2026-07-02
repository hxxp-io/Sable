package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The user's optional profile picture, kept in its own singleton table (separate from
 * [UserProfileEntity]) so the frequently-observed profile/appearance row never carries this heavy
 * BLOB. The image is stored ENCRYPTED at rest like everything else (SQLCipher, Part E) — it is PII,
 * never leaves the device, and is only shown inside the app (screenshots are blocked by FLAG_SECURE).
 *
 * [image] holds compressed bytes (the app down-scales + WebP/PNG-compresses before storing to keep
 * the row small). null / absent row = no picture set.
 */
@Entity(tableName = "profile_avatar")
data class ProfileAvatarEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = SINGLETON_ID,

    @ColumnInfo(name = "image", typeAffinity = ColumnInfo.BLOB)
    val image: ByteArray? = null,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    // ByteArray needs content-based equals/hashCode (data-class default compares array references).
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ProfileAvatarEntity) return false
        return id == other.id &&
            updatedAt == other.updatedAt &&
            (image?.contentEquals(other.image) ?: (other.image == null))
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + (image?.contentHashCode() ?: 0)
        result = 31 * result + updatedAt.hashCode()
        return result
    }

    companion object {
        const val SINGLETON_ID: Long = 1L
    }
}
