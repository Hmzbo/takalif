package app.takalif.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun get(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SettingsEntity)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY active DESC, title COLLATE NOCASE")
    suspend fun allIncludingArchived(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE active = 1 ORDER BY title COLLATE NOCASE")
    suspend fun active(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun byId(id: String): RuleEntity?

    @Insert
    suspend fun insert(entity: RuleEntity)

    @Update
    suspend fun update(entity: RuleEntity)

    @Query("UPDATE rules SET active = 0, paused = 0, paused_from = NULL, updated_at = :ts WHERE id = :id")
    suspend fun archive(id: String, ts: String)

    @Query("UPDATE rules SET paused = :paused, paused_from = :pausedFrom, updated_at = :ts WHERE id = :id")
    suspend fun setPaused(id: String, paused: Boolean, pausedFrom: String?, ts: String): Int

    @Query("UPDATE rules SET active = 1, paused = 0, paused_from = NULL, updated_at = :ts WHERE id = :id")
    suspend fun restore(id: String, ts: String): Int

    @Query("DELETE FROM rules")
    suspend fun deleteAll()
}

@Dao
interface RuleVersionDao {
    @Query("SELECT * FROM rule_versions ORDER BY rule_id, version")
    suspend fun all(): List<RuleVersionEntity>

    @Query("SELECT COALESCE(MAX(version), 0) FROM rule_versions WHERE rule_id = :ruleId")
    suspend fun maxVersion(ruleId: String): Int

    @Insert
    suspend fun insert(entity: RuleVersionEntity)

    @Query("DELETE FROM rule_versions")
    suspend fun deleteAll()
}

@Dao
interface OccurrenceDao {
    @Query(
        "SELECT * FROM occurrences WHERE scheduled_date BETWEEN :from AND :to " +
            "ORDER BY scheduled_date, rule_id",
    )
    suspend fun between(from: String, to: String): List<OccurrenceEntity>

    @Query("SELECT * FROM occurrences WHERE scheduled_date = :date ORDER BY rule_id")
    suspend fun onDate(date: String): List<OccurrenceEntity>

    @Query("SELECT * FROM occurrences ORDER BY scheduled_date, rule_id")
    suspend fun all(): List<OccurrenceEntity>

    @Query("SELECT * FROM occurrences WHERE id = :id")
    suspend fun byId(id: String): OccurrenceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: OccurrenceEntity): Long

    /** Restore path: the document was validated, duplicates must fail loudly. */
    @Insert
    suspend fun insert(entity: OccurrenceEntity)

    @Query("DELETE FROM occurrences")
    suspend fun deleteAll()

    /**
     * Pending guard + COALESCE: terminal rows are frozen, and a user note is
     * preserved when the update carries none (a sweep, for instance).
     */
    @Query(
        "UPDATE occurrences SET status = :status, note = COALESCE(:note, note), updated_at = :ts " +
            "WHERE id = :id AND status = 'pending'",
    )
    suspend fun updatePending(id: String, status: String, note: String?, ts: String): Int

    @Query("DELETE FROM occurrences WHERE id = :id AND status = 'pending'")
    suspend fun deletePending(id: String): Int

    @Query("DELETE FROM occurrences WHERE rule_id = :ruleId AND status = 'pending' AND scheduled_date > :today")
    suspend fun deleteFuturePending(ruleId: String, today: String): Int

    @Query("UPDATE occurrences SET status = :status, completed_at = :completedAt, updated_at = :ts WHERE id = :id")
    suspend fun setStatus(id: String, status: String, completedAt: String?, ts: String): Int

    @Query("UPDATE occurrences SET status = 'pending', completed_at = NULL, updated_at = :ts WHERE id = :id")
    suspend fun reset(id: String, ts: String): Int

    @Query("UPDATE occurrences SET note = :note, updated_at = :ts WHERE id = :id")
    suspend fun setNote(id: String, note: String?, ts: String): Int

    @Query(
        "UPDATE occurrences SET status = 'skipped', updated_at = :ts " +
            "WHERE id = :id AND status IN ('pending', 'missed', 'skipped')",
    )
    suspend fun excuse(id: String, ts: String): Int

    @Query(
        "UPDATE occurrences SET status = 'skipped', updated_at = :ts " +
            "WHERE scheduled_date BETWEEN :from AND :to AND status IN ('pending', 'missed')",
    )
    suspend fun bulkExcuse(from: String, to: String, ts: String): Int

    @Query(
        "UPDATE occurrences SET status = 'skipped', updated_at = :ts " +
            "WHERE scheduled_date BETWEEN :from AND :to AND status IN ('pending', 'missed') " +
            "AND rule_id IN (:ruleIds)",
    )
    suspend fun bulkExcuseForRules(from: String, to: String, ruleIds: List<String>, ts: String): Int

    @Query(
        "SELECT o.id AS id, o.rule_id AS rule_id, r.title AS rule_title, " +
            "o.scheduled_date AS scheduled_date, o.due_time AS due_time, " +
            "r.reminder_time AS reminder_time " +
            "FROM occurrences o JOIN rules r ON r.id = o.rule_id " +
            "WHERE o.scheduled_date = :today AND o.status = 'pending' " +
            "AND o.reminded_at IS NULL AND r.active = 1 AND r.paused = 0 AND r.reminder_time IS NOT NULL",
    )
    suspend fun dueReminderCandidates(today: String): List<DueReminderRow>

    @Query("UPDATE occurrences SET reminded_at = :ts, updated_at = :ts WHERE id IN (:ids)")
    suspend fun markReminded(ids: List<String>, ts: String)
}

data class DueReminderRow(
    val id: String,
    @ColumnInfo(name = "rule_id") val ruleId: String,
    @ColumnInfo(name = "rule_title") val ruleTitle: String,
    @ColumnInfo(name = "scheduled_date") val scheduledDate: String,
    @ColumnInfo(name = "due_time") val dueTime: String?,
    @ColumnInfo(name = "reminder_time") val reminderTime: String,
)

@Dao
interface SkipPeriodDao {
    @Query("SELECT * FROM skip_periods ORDER BY start_date")
    suspend fun all(): List<SkipPeriodEntity>

    @Query("SELECT * FROM skip_periods WHERE id = :id")
    suspend fun byId(id: String): SkipPeriodEntity?

    @Insert
    suspend fun insert(entity: SkipPeriodEntity)

    @Query("DELETE FROM skip_periods WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM skip_periods")
    suspend fun deleteAll()
}

@Dao
interface ExceptionDao {
    @Query("SELECT * FROM exceptions")
    suspend fun all(): List<ExceptionEntity>

    @Insert
    suspend fun insert(entity: ExceptionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: ExceptionEntity)

    @Query("DELETE FROM exceptions")
    suspend fun deleteAll()
}
