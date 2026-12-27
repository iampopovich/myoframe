package io.github.iampopovich.myoframe.tracker.data

import androidx.room.withTransaction
import io.github.iampopovich.myoframe.tracker.logic.ForgottenWorkout
import io.github.iampopovich.myoframe.tracker.logic.SetResult
import io.github.iampopovich.myoframe.tracker.logic.Strength
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Single entry point to workout data; screens never talk to the DAO directly. */
@Singleton
class TrackerRepository @Inject constructor(
    private val db: MyoframeDatabase,
    private val dao: TrackerDao,
) {
    private fun now() = System.currentTimeMillis()

    // Routines
    val routines: Flow<List<RoutineEntity>> = dao.routines()
    fun routine(id: Long) = dao.routine(id)
    fun slots(routineId: Long) = dao.slots(routineId)
    suspend fun slotsOnce(routineId: Long) = dao.slotsOnce(routineId)
    suspend fun createRoutine(name: String): Long = dao.insertRoutine(RoutineEntity(name = name, createdAt = now()))
    suspend fun renameRoutine(r: RoutineEntity, name: String) = dao.updateRoutine(r.copy(name = name))
    suspend fun deleteRoutine(id: Long) = dao.deleteRoutine(id)
    suspend fun addSlot(routineId: Long, exerciseId: String, hold: Boolean) {
        val position = dao.slotsOnce(routineId).size
        // Holds are counted in seconds: 3 x 20..40 s by default.
        val slot = if (hold) RoutineSlotEntity(routineId = routineId, position = position, exerciseId = exerciseId, sets = 2, repsMin = 20, repsMax = 40)
        else RoutineSlotEntity(routineId = routineId, position = position, exerciseId = exerciseId)
        dao.insertSlot(slot)
    }
    suspend fun updateSlot(s: RoutineSlotEntity) = dao.updateSlot(s)
    suspend fun deleteSlot(s: RoutineSlotEntity) = dao.deleteSlot(s)

    // Week plan: weekday (1..7) -> routine id
    val weekPlan: Flow<Map<Int, Long?>> = dao.weekPlan().map { list -> list.associate { it.weekday to it.routineId } }
    suspend fun setWeekday(weekday: Int, routineId: Long?) = dao.upsertWeekday(WeekPlanEntity(weekday, routineId))

    // Sessions
    val activeSession: Flow<SessionEntity?> = dao.activeSession()
    fun recentSessions(limit: Int = 10) = dao.recentSessions(limit)
    fun sets(sessionId: Long) = dao.sets(sessionId)
    fun setsSince(since: Long) = dao.setsSince(since)

    /** Starts a session, or returns the one already running (only one at a time). */
    suspend fun startSession(routineId: Long?): Long =
        dao.activeSessionOnce()?.id ?: dao.insertSession(SessionEntity(startedAt = now(), routineId = routineId))

    /** Ends the session; an empty one is dropped instead of cluttering the history. */
    suspend fun finishSession(id: Long, rpe: Int? = null) = db.withTransaction {
        val s = dao.activeSessionOnce()?.takeIf { it.id == id } ?: return@withTransaction
        if (dao.setCount(id) == 0) dao.deleteSession(id) else dao.updateSession(s.copy(endedAt = now(), rpe = rpe))
    }

    suspend fun discardSession(id: Long) = dao.deleteSession(id)

    /** Last activity of a session (latest set, else start) for the forgotten-workout question. */
    fun lastActivity(s: SessionEntity): Flow<Long> = dao.lastSetAt(s.id).map { ForgottenWorkout.lastActivity(s.startedAt, it) }

    /**
     * "Finish" of a forgotten workout: the sets stay and the workout ends at its last activity, not now
     * (hours later). A workout without sets is dropped, as at a normal finish.
     */
    suspend fun finishAtLastActivity(id: Long) = db.withTransaction {
        val s = dao.activeSessionOnce()?.takeIf { it.id == id } ?: return@withTransaction
        if (dao.setCount(id) == 0) dao.deleteSession(id)
        else dao.updateSession(s.copy(endedAt = ForgottenWorkout.lastActivity(s.startedAt, dao.lastSetAtOnce(id))))
    }

    suspend fun lastSets(exerciseId: String, excludeSession: Long) = dao.lastSetsOf(exerciseId, excludeSession)

    /** Logs a set; returns its id and whether it is a new estimated 1RM record for the exercise. */
    suspend fun logSet(sessionId: Long, exerciseId: String, weight: Double?, reps: Int?, durationS: Int?, rir: Int?, warmup: Boolean): Pair<Long, Boolean> =
        db.withTransaction {
            val history = dao.workSetsOf(exerciseId).map { SetResult(it.weight, it.reps) }
            val position = dao.setCount(sessionId)
            val id = dao.insertSet(
                SetEntity(
                    sessionId = sessionId, exerciseId = exerciseId, position = position,
                    kind = if (warmup) SetEntity.KIND_WARMUP else SetEntity.KIND_WORK,
                    weight = weight, reps = reps, durationS = durationS, rir = rir, createdAt = now(),
                ),
            )
            // A video recorded for this exercise since the last set belongs to this set.
            dao.attachMedia(sessionId, exerciseId, id)
            id to Strength.isRecord(SetResult(weight, reps, warmup), history)
        }

    suspend fun deleteSet(s: SetEntity) = dao.deleteSet(s)

    // Media
    fun mediaOfSession(sessionId: Long) = dao.mediaOfSession(sessionId)
    suspend fun media(id: Long) = dao.media(id)
    suspend fun mediaByPath(path: String) = dao.mediaByPath(path)
    suspend fun addRecording(path: String, sessionId: Long?, exerciseId: String?, durationMs: Long): Long =
        dao.insertMedia(MediaEntity(path = path, sessionId = sessionId, exerciseId = exerciseId, durationMs = durationMs, createdAt = now()))

    // Body weight
    val bodyWeights: Flow<List<BodyWeightEntity>> = dao.bodyWeights(30)
    val allBodyWeights: Flow<List<BodyWeightEntity>> = dao.allBodyWeightsFlow()
    suspend fun deleteBodyWeight(b: BodyWeightEntity) = dao.deleteBodyWeight(b)

    // Diary
    val finishedSessions: Flow<List<SessionEntity>> = dao.finishedSessions()
    val setCounts: Flow<Map<Long, Int>> = dao.setCounts().map { list -> list.associate { it.sessionId to it.sets } }
    /** Finished workouts with a new best 1RM estimate in some exercise. */
    val recordSessions: Flow<Set<Long>> = dao.finishedLoads().map { list ->
        Strength.recordSessions(list.map { Strength.SessionSet(it.sessionId, it.exerciseId, it.weight, it.reps, it.kind == SetEntity.KIND_WARMUP) })
    }
    fun session(id: Long): Flow<SessionEntity?> = dao.sessionFlow(id)
    suspend fun putBodyWeight(kg: Double, day: LocalDate = LocalDate.now()) = dao.putBodyWeight(BodyWeightEntity(day.toEpochDay(), kg))

    /** All workout data as JSON (spec 6: data.json of the export, schema version 1), plus [extra] top-level sections. */
    suspend fun exportJson(extra: Map<String, JsonElement> = emptyMap()): String {
        fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { (k, v) -> k to v.json() })
        val base = obj(
            "schema" to 1,
            "exportedAt" to now(),
            "routines" to dao.allRoutines().map { obj("id" to it.id, "name" to it.name, "createdAt" to it.createdAt) },
            "routineSlots" to dao.allSlots().map {
                obj("id" to it.id, "routineId" to it.routineId, "position" to it.position, "exerciseId" to it.exerciseId,
                    "sets" to it.sets, "repsMin" to it.repsMin, "repsMax" to it.repsMax)
            },
            "weekPlan" to dao.allWeekPlan().map { obj("weekday" to it.weekday, "routineId" to it.routineId) },
            "sessions" to dao.allSessions().map {
                obj("id" to it.id, "startedAt" to it.startedAt, "endedAt" to it.endedAt, "routineId" to it.routineId, "note" to it.note, "rpe" to it.rpe)
            },
            "sets" to dao.allSets().map {
                obj("id" to it.id, "sessionId" to it.sessionId, "exerciseId" to it.exerciseId, "position" to it.position,
                    "kind" to it.kind, "weight" to it.weight, "reps" to it.reps, "durationS" to it.durationS, "rir" to it.rir,
                    "createdAt" to it.createdAt)
            },
            "bodyWeight" to dao.allBodyWeights().map { obj("date" to LocalDate.ofEpochDay(it.epochDay).toString(), "kg" to it.kg) },
        )
        val data = JsonObject(base + extra)
        return Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), data)
    }

    /** Same JSON conversion as the export, for sections built elsewhere. */
    fun exportObject(vararg p: Pair<String, Any?>): JsonObject = JsonObject(p.associate { (k, v) -> k to v.json() })

    private fun Any?.json(): JsonElement = when (this) {
        null -> JsonNull
        is JsonElement -> this
        is Number -> JsonPrimitive(this)
        is String -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is List<*> -> JsonArray(map { it.json() })
        else -> JsonPrimitive(toString())
    }
}
