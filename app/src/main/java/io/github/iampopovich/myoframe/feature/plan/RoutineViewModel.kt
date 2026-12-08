package io.github.iampopovich.myoframe.feature.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.catalog.ExercisePicker
import io.github.iampopovich.myoframe.catalog.PickTarget
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.tracker.data.RoutineSlotEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RoutineUiState(
    val routine: RoutineEntity? = null,
    val slots: List<Pair<RoutineSlotEntity, Exercise?>> = emptyList(),
)

@HiltViewModel(assistedFactory = RoutineViewModel.Factory::class)
class RoutineViewModel @AssistedInject constructor(
    @Assisted private val routineId: Long,
    private val repo: TrackerRepository,
    private val picker: ExercisePicker,
    index: LibraryIndex,
) : ViewModel() {
    @AssistedFactory
    interface Factory { fun create(routineId: Long): RoutineViewModel }

    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }

    val state: StateFlow<RoutineUiState> = combine(repo.routine(routineId), repo.slots(routineId), catalog) { r, s, c ->
        RoutineUiState(r, s.map { it to c[it.exerciseId] })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RoutineUiState())

    fun requestExercise() = picker.request(PickTarget.Routine(routineId))
    fun rename(name: String) = viewModelScope.launch { state.value.routine?.let { repo.renameRoutine(it, name) } }
    fun update(slot: RoutineSlotEntity) = viewModelScope.launch { repo.updateSlot(slot) }
    fun remove(slot: RoutineSlotEntity) = viewModelScope.launch { repo.deleteSlot(slot) }
    fun delete(then: () -> Unit) = viewModelScope.launch { repo.deleteRoutine(routineId); then() }
}
