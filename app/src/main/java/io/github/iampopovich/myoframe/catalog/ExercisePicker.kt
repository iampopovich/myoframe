package io.github.iampopovich.myoframe.catalog

import io.github.iampopovich.myoframe.catalog.data.CatalogRepository
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Where a picked exercise goes. */
sealed interface PickTarget {
    data class Routine(val routineId: Long) : PickTarget
    data object Workout : PickTarget
}

/**
 * "Pick an exercise" use case: a screen asks with [request], the library (in pick mode) answers
 * with [deliver]. The result is applied right here, so it does not depend on which screens are
 * alive when the library closes.
 */
@Singleton
class ExercisePicker @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val tracker: TrackerRepository,
    private val catalog: CatalogRepository,
    private val workout: WorkoutState,
) {
    private var target: PickTarget? = null

    fun request(t: PickTarget) { target = t }

    fun deliver(exerciseId: String) {
        val t = target ?: return
        target = null
        when (t) {
            is PickTarget.Routine -> scope.launch {
                val hold = catalog.exercise(exerciseId)?.hold == true
                tracker.addSlot(t.routineId, exerciseId, hold)
            }
            PickTarget.Workout -> workout.addExercise(exerciseId)
        }
    }
}
