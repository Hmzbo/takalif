package app.takalif.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities for the on-device SQLite database.
 *
 * Field-for-field the same tables and columns as the `v0.1.0` server schema:
 * snake_case column names, STRICT-style type discipline via Kotlin types,
 * unique constraints as unique indices, and foreign keys with ON DELETE CASCADE.
 * `push_subscriptions` is deliberately absent — there is no server; reminders
 * are local notifications.
 *
 * Boolean columns (`track_streak`, `active`) map to SQLite INTEGER 0/1 as
 * before. Occurrence `status` stays a TEXT column restricted to the four
 * domain statuses.
 */

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val timezone: String,
    @ColumnInfo(name = "day_rollover") val dayRollover: String,
    @ColumnInfo(name = "lookback_days") val lookbackDays: Int,
    @ColumnInfo(name = "lookahead_days") val lookaheadDays: Int,
    @ColumnInfo(name = "default_calendar") val defaultCalendar: String,
    val email: String?,
    @ColumnInfo(name = "ntfy_topic") val ntfyTopic: String?,
    @ColumnInfo(name = "ntfy_server") val ntfyServer: String?,
)

@Entity(
    tableName = "rules",
    indices = [Index("active")],
)
data class RuleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String?,
    val rrule: String,
    @ColumnInfo(name = "dtstart_date") val dtstartDate: String,
    @ColumnInfo(name = "due_time") val dueTime: String?,
    val calendar: String,
    @ColumnInfo(name = "reminder_time") val reminderTime: String?,
    @ColumnInfo(name = "created_date") val createdDate: String,
    @ColumnInfo(name = "track_streak") val trackStreak: Boolean,
    val category: String?,
    val active: Boolean,
    val paused: Boolean = false,
    @ColumnInfo(name = "paused_from") val pausedFrom: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
)

@Entity(
    tableName = "rule_versions",
    foreignKeys = [
        ForeignKey(
            entity = RuleEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["rule_id", "effective_from"]),
        Index(value = ["rule_id", "version"], unique = true),
    ],
)
data class RuleVersionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "rule_id") val ruleId: String,
    val version: Int,
    val rrule: String,
    @ColumnInfo(name = "dtstart_date") val dtstartDate: String,
    @ColumnInfo(name = "effective_from") val effectiveFrom: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
)

/** The ledger. `scheduled_date` is a local civil date, never a UTC instant. */
@Entity(
    tableName = "occurrences",
    foreignKeys = [
        ForeignKey(
            entity = RuleEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["rule_id", "scheduled_date"], unique = true),
        Index("scheduled_date"),
        Index(value = ["rule_id", "status"]),
    ],
)
data class OccurrenceEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "rule_id") val ruleId: String,
    @ColumnInfo(name = "rule_version") val ruleVersion: Int,
    @ColumnInfo(name = "scheduled_date") val scheduledDate: String,
    @ColumnInfo(name = "due_time") val dueTime: String?,
    val status: String,
    @ColumnInfo(name = "completed_at") val completedAt: String?,
    val note: String?,
    @ColumnInfo(name = "reminded_at") val remindedAt: String?,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
)

@Entity(
    tableName = "skip_periods",
    indices = [Index(value = ["start_date", "end_date"])],
)
data class SkipPeriodEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "start_date") val startDate: String,
    @ColumnInfo(name = "end_date") val endDate: String,
    val reason: String?,
    @ColumnInfo(name = "created_at") val createdAt: String,
)

@Entity(
    tableName = "exceptions",
    foreignKeys = [
        ForeignKey(
            entity = RuleEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["rule_id", "date"], unique = true)],
)
data class ExceptionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "rule_id") val ruleId: String,
    val date: String,
)
