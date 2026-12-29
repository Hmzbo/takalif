package app.takalif.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The on-device database — one writer, one SQLite file, no server.
 * The schema is defined by the Room entities in [Entities.kt].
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
    version = 2,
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

        /** Adds the per-rule paused state; existing rows start un-paused. */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE rules ADD COLUMN paused INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rules ADD COLUMN paused_from TEXT")
            }
        }

        @Volatile
        private var instance: TakalifDatabase? = null

        fun get(context: Context): TakalifDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TakalifDatabase::class.java,
                    NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
