package com.hxxp.sable.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.hxxp.sable.data.db.dao.FlowLogDao
import com.hxxp.sable.data.db.dao.PeriodDao
import com.hxxp.sable.data.db.dao.ProfileAvatarDao
import com.hxxp.sable.data.db.dao.SymptomDao
import com.hxxp.sable.data.db.dao.UserProfileDao
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity

/**
 * The encrypted Room database for Sable.
 *
 * SECURITY (Part E): this database is opened ONLY through [com.hxxp.sable.data.db.SableDatabaseFactory],
 * which wires SQLCipher's SupportOpenHelperFactory with a Keystore-wrapped passphrase. There is no
 * unencrypted code path to this DB.
 *
 * DATA INTEGRITY (Part F):
 *  • [exportSchema] = true — the generated versioned schema JSONs (app/schemas/) are COMMITTED and
 *    are what migrations and MigrationTestHelper validate against. Never delete them.
 *  • Every schema change bumps [VERSION] and ships an explicit Migration (see
 *    [com.hxxp.sable.data.db.migration.Migrations]); destructive fallback is banned.
 *
 * No TypeConverters are declared: all columns are primitives (Long/Int/String/Boolean). Enums are
 * persisted as stable Int codes (see Enums.kt), and calendar dates as epoch-day Longs — both to keep
 * storage refactor-proof and migration-safe.
 */
@Database(
    entities = [
        PeriodEntity::class,
        FlowLogEntity::class,
        SymptomDefinitionEntity::class,
        SymptomLogEntity::class,
        UserProfileEntity::class,
        ProfileAvatarEntity::class,
    ],
    version = SableDatabase.VERSION,
    exportSchema = true,
)
abstract class SableDatabase : RoomDatabase() {

    abstract fun periodDao(): PeriodDao
    abstract fun flowLogDao(): FlowLogDao
    abstract fun symptomDao(): SymptomDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun profileAvatarDao(): ProfileAvatarDao

    companion object {
        /**
         * Current schema version. Bump on EVERY schema change, with a matching Migration (Part F.3).
         * v2 (Settings & Theming): added appearance columns to user_profile + the profile_avatar table.
         */
        const val VERSION: Int = 2

        /** On-disk database file name. */
        const val DB_FILE_NAME: String = "sable.db"
    }
}
