package io.github.iampopovich.myoframe.tracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Set count of one session (a plain COUNT for the Diary row). */
data class SessionSetCount(val sessionId: Long, val sets: Int)

/** What a set needs for finding records over the whole history (Diary). */
data class SessionSetLoad(val sessionId: Long, val exerciseId: String, val kind: String, val weight: Double?, val reps: Int?)

/** An analysed video without its pose blob (Diary feed, export). */
data class PoseTrackInfo(
    val videoUri: String,
    val frameCount: Int,
    val createdAt: Long,
    val displayName: String? = null,
    val durationMs: Long? = null,
    val repSpec: String? = null,
    val model: String = "",
)

@Dao
interface TrackerDao {
    // Routines
    @Query("SELECT * FROM routine ORDER BY name") fun routines(): Flow<List<RoutineEntity>>
    @Query("SELECT * FROM routine WHERE id = :id") fun routine(id: Long): Flow<RoutineEntity?>
    @Insert suspend fun insertRoutine(r: RoutineEntity): Long
    @Update suspend fun updateRoutine(r: RoutineEntity)
    @Query("DELETE FROM routine WHERE id = :id") suspend fun deleteRoutine(id: Long)

    @Query("SELECT * FROM routine_slot WHERE routineId = :routineId ORDER BY position") fun slots(routineId: Long): Flow<List<RoutineSlotEntity>>
    @Query("SELECT * FROM routine_slot WHERE routineId = :routineId ORDER BY position") suspend fun slotsOnce(routineId: Long): List<RoutineSlotEntity>
    @Insert suspend fun insertSlot(s: RoutineSlotEntity): Long
    @Update suspend fun updateSlot(s: RoutineSlotEntity)
    @Delete suspend fun deleteSlot(s: RoutineSlotEntity)

    // Week plan
    @Query("SELECT * FROM week_plan") fun weekPlan(): Flow<List<WeekPlanEntity>>
    @Upsert suspend fun upsertWeekday(w: WeekPlanEntity)

    // Sessions and sets
    @Query("SELECT * FROM session WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1") fun activeSession(): Flow<SessionEntity?>
    @Query("SELECT * FROM session WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1") suspend fun activeSessionOnce(): SessionEntity?
    @Query("SELECT * FROM session WHERE endedAt IS NOT NULL ORDER BY startedAt DESC LIMIT :limit") fun recentSessions(limit: Int): Flow<List<SessionEntity>>
    /** Finished sessions for the Diary feed, newest first. */
    @Query("SELECT * FROM session WHERE endedAt IS NOT NULL ORDER BY startedAt DESC") fun finishedSessions(): Flow<List<SessionEntity>>
    @Query("SELECT * FROM session WHERE id = :id") fun sessionFlow(id: Long): Flow<SessionEntity?>
    /** How many sets each session has (Diary rows). */
    @Query("SELECT sessionId, COUNT(*) AS sets FROM set_entry GROUP BY sessionId") fun setCounts(): Flow<List<SessionSetCount>>
    /** Sets with a weight of finished workouts, oldest workout first, the sets of one workout together. */
    @Query(
        """SELECT e.sessionId, e.exerciseId, e.kind, e.weight, e.reps FROM set_entry e JOIN session s ON s.id = e.sessionId
           WHERE s.endedAt IS NOT NULL AND e.weight IS NOT NULL AND e.reps IS NOT NULL ORDER BY s.startedAt, s.id, e.position"""
    )
    fun finishedLoads(): Flow<List<SessionSetLoad>>
    @Insert suspend fun insertSession(s: SessionEntity): Long
    @Update suspend fun updateSession(s: SessionEntity)
    @Query("DELETE FROM session WHERE id = :id") suspend fun deleteSession(id: Long)

    @Query("SELECT * FROM set_entry WHERE sessionId = :sessionId ORDER BY position") fun sets(sessionId: Long): Flow<List<SetEntity>>
    @Query("SELECT COUNT(*) FROM set_entry WHERE sessionId = :sessionId") suspend fun setCount(sessionId: Long): Int
    @Insert suspend fun insertSet(s: SetEntity): Long
    @Delete suspend fun deleteSet(s: SetEntity)

    /** Sets of [exerciseId] from the latest finished session that has any, for hints. */
    @Query(
        """SELECT * FROM set_entry WHERE exerciseId = :exerciseId AND sessionId = (
             SELECT s.id FROM session s JOIN set_entry e ON e.sessionId = s.id
             WHERE e.exerciseId = :exerciseId AND s.id != :excludeSession
             ORDER BY s.startedAt DESC LIMIT 1) ORDER BY position"""
    )
    suspend fun lastSetsOf(exerciseId: String, excludeSession: Long): List<SetEntity>

    @Query("SELECT * FROM set_entry WHERE exerciseId = :exerciseId AND kind = 'work' AND id != :excludeSet")
    suspend fun workSetsOf(exerciseId: String, excludeSet: Long = -1): List<SetEntity>

    /** All sets since [since] (epoch ms), with the session start time, for weekly volume. */
    @Query("SELECT e.* FROM set_entry e JOIN session s ON s.id = e.sessionId WHERE s.startedAt >= :since")
    fun setsSince(since: Long): Flow<List<SetEntity>>

    // Raw reads for the LLM prompt (spec 4.10)
    @Query("SELECT * FROM session WHERE id = :id") suspend fun session(id: Long): SessionEntity?
    // Bounded on both sides: a record dated after the period (wrong clock) never goes into the prompt.
    @Query("SELECT * FROM session WHERE startedAt >= :from AND startedAt < :until ORDER BY startedAt")
    suspend fun sessionsBetween(from: Long, until: Long): List<SessionEntity>
    @Query("SELECT e.* FROM set_entry e JOIN session s ON s.id = e.sessionId WHERE s.startedAt >= :from AND s.startedAt < :until ORDER BY e.sessionId, e.position")
    suspend fun setsOfSessionsBetween(from: Long, until: Long): List<SetEntity>
    @Query("SELECT * FROM body_weight WHERE epochDay >= :fromDay AND epochDay <= :toDay ORDER BY epochDay")
    suspend fun bodyWeightsBetween(fromDay: Long, toDay: Long): List<BodyWeightEntity>

    /** Time of the latest set of a session (forgotten-workout check), null without sets. */
    @Query("SELECT MAX(createdAt) FROM set_entry WHERE sessionId = :sessionId") fun lastSetAt(sessionId: Long): Flow<Long?>
    @Query("SELECT MAX(createdAt) FROM set_entry WHERE sessionId = :sessionId") suspend fun lastSetAtOnce(sessionId: Long): Long?

    // Body weight
    @Query("SELECT * FROM body_weight ORDER BY epochDay DESC LIMIT :limit") fun bodyWeights(limit: Int): Flow<List<BodyWeightEntity>>
    @Query("SELECT * FROM body_weight ORDER BY epochDay DESC") fun allBodyWeightsFlow(): Flow<List<BodyWeightEntity>>
    @Delete suspend fun deleteBodyWeight(b: BodyWeightEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putBodyWeight(b: BodyWeightEntity)

    // Media
    @Insert suspend fun insertMedia(m: MediaEntity): Long
    @Query("SELECT * FROM media WHERE sessionId = :sessionId") fun mediaOfSession(sessionId: Long): Flow<List<MediaEntity>>
    @Query("UPDATE media SET setId = :setId WHERE sessionId = :sessionId AND exerciseId = :exerciseId AND setId IS NULL")
    suspend fun attachMedia(sessionId: Long, exerciseId: String, setId: Long)
    @Query("SELECT * FROM media WHERE id = :id") suspend fun media(id: Long): MediaEntity?
    @Query("SELECT * FROM media WHERE path = :path LIMIT 1") suspend fun mediaByPath(path: String): MediaEntity?

    // Export
    @Query("SELECT * FROM routine") suspend fun allRoutines(): List<RoutineEntity>
    @Query("SELECT * FROM routine_slot") suspend fun allSlots(): List<RoutineSlotEntity>
    @Query("SELECT * FROM week_plan") suspend fun allWeekPlan(): List<WeekPlanEntity>
    @Query("SELECT * FROM session") suspend fun allSessions(): List<SessionEntity>
    @Query("SELECT * FROM set_entry") suspend fun allSets(): List<SetEntity>
    @Query("SELECT * FROM body_weight") suspend fun allBodyWeights(): List<BodyWeightEntity>
}
