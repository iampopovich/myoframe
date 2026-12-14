package io.github.iampopovich.myoframe.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.tracker.ActiveWorkout
import io.github.iampopovich.myoframe.tracker.RunningWorkout
import io.github.iampopovich.myoframe.tracker.StartWorkout
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class TodayUiState(
    /** False until the plan and the running workout were read (no "rest day" flash while loading). */
    val loaded: Boolean = false,
    val weekday: Int = LocalDate.now().dayOfWeek.value,
    val routine: RoutineEntity? = null,
    val exercises: List<Exercise> = emptyList(),
    /** Any weekday has a routine: without a plan Today offers to create one instead of "rest day". */
    val hasPlan: Boolean = false,
    val running: RunningWorkout? = null,
    val latestWeight: BodyWeightEntity? = null,
    /** Latest wellbeing entry, shown as is (time + kind); nothing derived. */
    val lastEntry: MoodEntryEntity? = null,
)

private data class TodayPlan(val weekday: Int, val routine: RoutineEntity?, val exercises: List<Exercise>, val hasPlan: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    repo: TrackerRepository,
    private val startWorkout: StartWorkout,
    private val active: ActiveWorkout,
    wellbeing: WellbeingRepository,
    index: LibraryIndex,
) : ViewModel() {
    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }

    // The ViewModel lives as long as the activity (tabs keep theirs): the weekday is read on every
    // (re)subscription, not once at construction, so Today follows midnight.
    private val todayPlan = combine(repo.weekPlan, repo.routines) { plan, routines ->
        val today = LocalDate.now().dayOfWeek.value
        val ids = routines.map { it.id }.toSet()
        val r = plan[today]?.let { id -> routines.firstOrNull { it.id == id } }
        Triple(today, r, plan.values.any { it != null && it in ids })
    }.flatMapLatest { (today, r, hasPlan) ->
        if (r == null) flowOf(TodayPlan(today, null, emptyList(), hasPlan))
        else combine(repo.slots(r.id), catalog) { slots, c -> TodayPlan(today, r, slots.mapNotNull { c[it.exerciseId] }, hasPlan) }
    }

    val state: StateFlow<TodayUiState> = combine(todayPlan, active.running, repo.bodyWeights, wellbeing.entries) { p, running, w, entries ->
        TodayUiState(true, p.weekday, p.routine, p.exercises, p.hasPlan, running, w.firstOrNull(), entries.firstOrNull())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun start(routineId: Long?, then: () -> Unit) = viewModelScope.launch { startWorkout(routineId); then() }

    fun finishForgotten(sessionId: Long) = viewModelScope.launch { active.finishForgotten(sessionId) }

    fun discard(sessionId: Long) = viewModelScope.launch { active.discard(sessionId) }
}
