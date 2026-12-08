package io.github.iampopovich.myoframe.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlanUiState(val routines: List<RoutineEntity> = emptyList(), val week: Map<Int, Long?> = emptyMap())

@HiltViewModel
class PlanViewModel @Inject constructor(private val repo: TrackerRepository) : ViewModel() {
    val state: StateFlow<PlanUiState> = combine(repo.routines, repo.weekPlan, ::PlanUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanUiState())

    fun createRoutine(name: String, then: (Long) -> Unit) = viewModelScope.launch { then(repo.createRoutine(name)) }
    fun assign(weekday: Int, routineId: Long?) = viewModelScope.launch { repo.setWeekday(weekday, routineId) }
}
