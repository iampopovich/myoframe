package io.github.iampopovich.myoframe.tracker

import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Starts a workout (or resumes the running one) and clears the transient state of an old one. */
class StartWorkout @Inject constructor(private val repo: TrackerRepository, private val state: WorkoutState) {
    suspend operator fun invoke(routineId: Long?): Long {
        if (repo.activeSession.first() == null) state.reset()
        return repo.startSession(routineId)
    }
}
