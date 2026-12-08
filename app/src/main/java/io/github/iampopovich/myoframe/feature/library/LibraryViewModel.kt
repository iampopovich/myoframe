package io.github.iampopovich.myoframe.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryFilters(
    val query: String = "",
    val muscle: Muscle? = null,
    val category: String? = null,
    val equipment: String? = null,
)

data class LibraryUiState(
    val loading: Boolean = true,
    val filters: LibraryFilters = LibraryFilters(),
    /** The pages loaded so far; [found] is the full number of matches. */
    val results: List<Exercise> = emptyList(),
    val found: Int = 0,
    val total: Int = 0,
) {
    val hasMore: Boolean get() = results.size < found
}

@OptIn(FlowPreview::class)
@HiltViewModel(assistedFactory = LibraryViewModel.Factory::class)
class LibraryViewModel @AssistedInject constructor(
    @Assisted initialMuscle: Muscle?,
    private val libraryIndex: LibraryIndex,
    private val picker: io.github.iampopovich.myoframe.catalog.ExercisePicker,
) : ViewModel() {

    @AssistedFactory
    interface Factory { fun create(initialMuscle: Muscle?): LibraryViewModel }

    private val filters = MutableStateFlow(LibraryFilters(muscle = initialMuscle))
    private val index = MutableStateFlow<LibraryIndex.Index?>(null)
    private val pages = MutableStateFlow(1)

    /** Full match list for the current filters; searching runs off the main thread. */
    private val matches = combine(filters.debounce { if (it.query.isEmpty()) 0 else 150 }, index) { f, idx ->
        idx?.let { f to compute(it, f) }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<LibraryUiState> = combine(matches, pages, filters) { m, p, f ->
        if (m == null) return@combine LibraryUiState(filters = f)
        val (_, list) = m
        LibraryUiState(
            loading = false,
            filters = f,
            results = list.take(p * PAGE),
            found = list.size,
            total = index.value?.exercises?.size ?: 0,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState(filters = filters.value))

    init {
        viewModelScope.launch { index.value = libraryIndex.get() }
    }

    private fun compute(idx: LibraryIndex.Index, f: LibraryFilters): List<Exercise> {
        val filtered = idx.search.search(f.query).filter { e ->
            (f.muscle == null || e.involves(f.muscle)) &&
                (f.category == null || e.category == f.category) &&
                (f.equipment == null || e.equipment == f.equipment)
        }
        // Browsing a muscle without a query: exercises that load it most come first.
        return if (f.muscle != null && f.query.isBlank()) filtered.sortedByDescending { relevance(it, f.muscle) } else filtered
    }

    private fun relevance(e: Exercise, m: Muscle): Float =
        e.muscles.filter { it.muscle == m }.maxOf { em ->
            em.weight * when (em.role) {
                MuscleRole.PRIME -> 1f
                MuscleRole.STRETCHED -> 0.9f
                MuscleRole.SYNERGIST -> 0.6f
                MuscleRole.STABILIZER -> 0.2f
            }
        }

    /** Pick mode: hand the exercise to whoever asked for it. */
    fun pick(id: String) = picker.deliver(id)

    /** Next page when the list is scrolled close to its end. */
    fun onLoadMore() { if (state.value.hasMore) pages.update { it + 1 } }

    private fun setFilters(change: (LibraryFilters) -> LibraryFilters) {
        filters.update(change)
        pages.value = 1
    }

    fun onQueryChange(q: String) = setFilters { it.copy(query = q) }
    fun onMuscle(m: Muscle?) = setFilters { it.copy(muscle = m) }
    fun onCategory(c: String?) = setFilters { it.copy(category = c) }
    fun onEquipment(e: String?) = setFilters { it.copy(equipment = e) }

    private companion object {
        const val PAGE = 40
    }
}
