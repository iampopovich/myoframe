package io.github.iampopovich.myoframe.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.tracker.StartWorkout
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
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
    val weekday: Int = LocalDate.now().dayOfWeek.value,
    val routine: RoutineEntity? = null,
    val exercises: List<Exercise> = emptyList(),
    val active: SessionEntity? = null,
    val latestWeight: BodyWeightEntity? = null,
    /** Latest wellbeing entry, shown as is (time + kind); nothing derived. */
    val lastEntry: MoodEntryEntity? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    repo: TrackerRepository,
    private val startWorkout: StartWorkout,
    wellbeing: WellbeingRepository,
    index: LibraryIndex,
) : ViewModel() {
    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }
    private val today = LocalDate.now().dayOfWeek.value

    private val todayRoutine = combine(repo.weekPlan, repo.routines) { plan, routines ->
        plan[today]?.let { id -> routines.firstOrNull { it.id == id } }
    }.flatMapLatest { r ->
        if (r == null) flowOf(null to emptyList())
        else combine(repo.slots(r.id), catalog) { slots, c -> r to slots.mapNotNull { c[it.exerciseId] } }
    }

    val state: StateFlow<TodayUiState> = combine(todayRoutine, repo.activeSession, repo.bodyWeights, wellbeing.entries) { (r, ex), a, w, entries ->
        TodayUiState(today, r, ex, a, w.firstOrNull(), entries.firstOrNull())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun start(routineId: Long?, then: () -> Unit) = viewModelScope.launch { startWorkout(routineId); then() }
}
