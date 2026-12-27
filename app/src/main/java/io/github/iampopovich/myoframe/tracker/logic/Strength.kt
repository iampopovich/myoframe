package io.github.iampopovich.myoframe.tracker.logic

import kotlin.math.roundToInt

/** A performed or planned set reduced to what progression and records need. */
data class SetResult(val weight: Double?, val reps: Int?, val warmup: Boolean = false)

object Strength {
    /** Epley estimate; null above 12 reps (unreliable, openGym rule) or without weight. */
    fun oneRepMax(weight: Double?, reps: Int?): Double? {
        if (weight == null || reps == null || reps < 1 || reps > 12 || weight <= 0) return null
        return if (reps == 1) weight else weight * (1 + reps / 30.0)
    }

    /** Best 1RM estimate over work sets. */
    fun best(sets: List<SetResult>): Double? = sets.filter { !it.warmup }.mapNotNull { oneRepMax(it.weight, it.reps) }.maxOrNull()

    /** A new set is a record when its estimate beats every earlier work set of the exercise. */
    fun isRecord(new: SetResult, history: List<SetResult>): Boolean {
        if (new.warmup) return false
        val e = oneRepMax(new.weight, new.reps) ?: return false
        val prev = best(history) ?: return history.none { !it.warmup && it.weight != null }
        return e > prev + 1e-6
    }

    /** A set with the workout it belongs to, for [recordSessions]. */
    data class SessionSet(val sessionId: Long, val exerciseId: String, val weight: Double?, val reps: Int?, val warmup: Boolean)

    /**
     * Workouts that beat the best 1RM estimate of all earlier workouts in at least one exercise.
     * [sets] go from the oldest workout to the newest, the sets of one workout together. The first
     * workout with an exercise only sets the mark: there is nothing to beat yet.
     */
    fun recordSessions(sets: List<SessionSet>): Set<Long> {
        val best = HashMap<String, Double>()
        val records = HashSet<Long>()
        var from = 0
        while (from < sets.size) {
            val session = sets[from].sessionId
            var until = from
            val here = HashMap<String, Double>()
            while (until < sets.size && sets[until].sessionId == session) {
                val s = sets[until++]
                val e = if (s.warmup) null else oneRepMax(s.weight, s.reps)
                if (e != null) here.merge(s.exerciseId, e, ::maxOf)
            }
            here.forEach { (exercise, e) ->
                val prev = best[exercise]
                if (prev != null && e > prev + 1e-6) records += session
                if (prev == null || e > prev) best[exercise] = e
            }
            from = until
        }
        return records
    }

    /** Next target and why, so the UI can explain it (spec 4.3). */
    data class Suggestion(val weight: Double?, val reps: Int, val reason: Reason)
    enum class Reason { FIRST_TIME, ADD_WEIGHT, ADD_REPS, REPEAT }

    /**
     * Double progression: work in [repsMin]..[repsMax]; when every work set of last time reached
     * [repsMax], add [step] and drop back to [repsMin]; otherwise keep the weight and aim for one
     * more rep than the weakest set.
     */
    fun suggest(last: List<SetResult>, repsMin: Int, repsMax: Int, step: Double = 2.5): Suggestion {
        val work = last.filter { !it.warmup && it.reps != null }
        if (work.isEmpty()) return Suggestion(null, repsMin, Reason.FIRST_TIME)
        val weight = work.mapNotNull { it.weight }.maxOrNull()
        val minReps = work.minOf { it.reps!! }
        return when {
            minReps >= repsMax && weight != null -> Suggestion(roundTo(weight + step, step), repsMin, Reason.ADD_WEIGHT)
            minReps < repsMin -> Suggestion(weight, repsMin, Reason.REPEAT)
            else -> Suggestion(weight, (minReps + 1).coerceAtMost(repsMax), Reason.ADD_REPS)
        }
    }

    private fun roundTo(v: Double, step: Double) = (v / step).roundToInt() * step
}
