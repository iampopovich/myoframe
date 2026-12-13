package io.github.iampopovich.myoframe.tracker

import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** The running workout with its last activity (latest set, else start). */
data class RunningWorkout(val session: SessionEntity, val lastActivity: Long)

/**
 * The running workout for the shell and Today, and the two answers to "Finish or discard?" of a forgotten
 * workout. Nothing happens automatically: both actions are the user's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ActiveWorkout @Inject constructor(private val repo: TrackerRepository, private val state: WorkoutState) {
    val running: Flow<RunningWorkout?> = repo.activeSession.flatMapLatest { s ->
        if (s == null) flowOf(null) else repo.lastActivity(s).map { RunningWorkout(s, it) }
    }

    /** Keeps the sets; the workout ends at its last activity. */
    suspend fun finishForgotten(sessionId: Long) {
        repo.finishAtLastActivity(sessionId)
        state.reset()
    }

    /** Deletes the workout with its sets (the UI confirms first). */
    suspend fun discard(sessionId: Long) {
        repo.discardSession(sessionId)
        state.reset()
    }
}
