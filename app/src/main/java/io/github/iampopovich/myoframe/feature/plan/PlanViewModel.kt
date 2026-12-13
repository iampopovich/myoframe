package io.github.iampopovich.myoframe.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlanUiState(val routines: List<RoutineEntity> = emptyList(), val week: Map<Int, Long?> = emptyMap())

@HiltViewModel
class PlanViewModel @Inject constructor(
    private val repo: TrackerRepository,
    val bodyMap: BodyMapRepository,
    index: LibraryIndex,
) : ViewModel() {
    /** null until routines and the week plan were read: no "Rest" flash on every day while loading. */
    val state: StateFlow<PlanUiState?> = combine(repo.routines, repo.weekPlan, ::PlanUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val since = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }

    /**
     * Muscle map "balance" colouring (spec 4.2): work sets per muscle over the last 7 days.
     * A prime mover counts a full set, a synergist half; warm-ups and stretches do not count.
     */
    val weeklySets: StateFlow<Map<Muscle, Float>> = combine(repo.setsSince(since), catalog) { sets, cat ->
        val volume = mutableMapOf<Muscle, Float>()
        sets.filter { it.kind == SetEntity.KIND_WORK }.forEach { s ->
            cat[s.exerciseId]?.muscles?.forEach { m ->
                val share = when (m.role) {
                    MuscleRole.PRIME -> 1f
                    MuscleRole.SYNERGIST -> 0.5f
                    else -> 0f
                }
                if (share > 0) volume[m.muscle] = (volume[m.muscle] ?: 0f) + share
            }
        }
        volume
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun createRoutine(name: String, then: (Long) -> Unit) = viewModelScope.launch { then(repo.createRoutine(name)) }
    fun assign(weekday: Int, routineId: Long?) = viewModelScope.launch { repo.setWeekday(weekday, routineId) }
}
