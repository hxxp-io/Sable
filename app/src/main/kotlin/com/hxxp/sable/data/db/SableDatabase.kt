package com.hxxp.sable.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.hxxp.sable.data.db.dao.FlowLogDao
import com.hxxp.sable.data.db.dao.PeriodDao
import com.hxxp.sable.data.db.dao.ProfileAvatarDao
import com.hxxp.sable.data.db.dao.SymptomDao
import com.hxxp.sable.data.db.dao.TrackerDao
import com.hxxp.sable.data.db.dao.UserProfileDao
import com.hxxp.sable.data.db.dao.WeightDao
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.db.entity.WeightLogEntity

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
        TrackerLogEntity::class,
        WeightLogEntity::class,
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
    abstract fun trackerDao(): TrackerDao
    abstract fun weightDao(): WeightDao

    companion object {
        /**
         * Current schema version. Bump on EVERY schema change, with a matching Migration (Part F.3).
         * v2 (Settings & Theming): added appearance columns to user_profile + the profile_avatar table.
         * v3 (Daily trackers, Tasks 2–4): added the tracker_logs table (unified daily-tracker model).
         * v4 (Weight tracking, Task 5): added the weight_logs table + user_profile.weight_unit_code.
         */
        const val VERSION: Int = 4

        /** On-disk database file name. */
        const val DB_FILE_NAME: String = "sable.db"
    }
}
