package app.takalif.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The on-device database — one writer, one SQLite file, no server.
 * Schema mirrors `packages/server/src/schema.sql` (minus push_subscriptions,
 * which have no meaning without a server).
 */
@Database(
    entities = [
        SettingsEntity::class,
        RuleEntity::class,
        RuleVersionEntity::class,
        OccurrenceEntity::class,
        SkipPeriodEntity::class,
        ExceptionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TakalifDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun ruleDao(): RuleDao
    abstract fun ruleVersionDao(): RuleVersionDao
    abstract fun occurrenceDao(): OccurrenceDao
    abstract fun skipPeriodDao(): SkipPeriodDao
    abstract fun exceptionDao(): ExceptionDao

    companion object {
        const val NAME = "takalif.sqlite"

        @Volatile
        private var instance: TakalifDatabase? = null

        fun get(context: Context): TakalifDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TakalifDatabase::class.java,
                    NAME,
                ).build().also { instance = it }
            }
    }
}
