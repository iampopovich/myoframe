package io.github.iampopovich.myoframe.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.catalog.data.CatalogRepository
import io.github.iampopovich.myoframe.catalog.model.Exercise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ExerciseDetailUiState {
    data object Loading : ExerciseDetailUiState
    data object NotFound : ExerciseDetailUiState
    data class Ready(val exercise: Exercise) : ExerciseDetailUiState
}

@HiltViewModel(assistedFactory = ExerciseDetailViewModel.Factory::class)
class ExerciseDetailViewModel @AssistedInject constructor(
    @Assisted exerciseId: String,
    catalog: CatalogRepository,
    val bodyMap: BodyMapRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory { fun create(exerciseId: String): ExerciseDetailViewModel }

    private val _state = MutableStateFlow<ExerciseDetailUiState>(ExerciseDetailUiState.Loading)
    val state: StateFlow<ExerciseDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = catalog.exercise(exerciseId)?.let { ExerciseDetailUiState.Ready(it) } ?: ExerciseDetailUiState.NotFound
        }
    }
}
