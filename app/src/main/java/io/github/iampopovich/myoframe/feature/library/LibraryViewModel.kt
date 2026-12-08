package io.github.iampopovich.myoframe.feature.library

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.catalog.data.CatalogRepository
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.ExerciseSearch
import io.github.iampopovich.myoframe.catalog.ui.CatalogLabels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val results: List<Exercise> = emptyList(),
    val total: Int = 0,
)

@HiltViewModel(assistedFactory = LibraryViewModel.Factory::class)
class LibraryViewModel @AssistedInject constructor(
    @Assisted initialMuscle: Muscle?,
    @ApplicationContext private val context: Context,
    private val catalog: CatalogRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory { fun create(initialMuscle: Muscle?): LibraryViewModel }

    private val filters = MutableStateFlow(LibraryFilters(muscle = initialMuscle))
    private val search = MutableStateFlow<Pair<List<Exercise>, ExerciseSearch>?>(null)

    val state: StateFlow<LibraryUiState> = combine(filters, search) { f, s ->
        if (s == null) return@combine LibraryUiState(filters = f)
        val (all, engine) = s
        val filtered = engine.search(f.query).filter { e ->
            (f.muscle == null || e.involves(f.muscle)) &&
                (f.category == null || e.category == f.category) &&
                (f.equipment == null || e.equipment == f.equipment)
        }
        // Browsing a muscle without a query: exercises that load it most come first.
        val results = if (f.muscle != null && f.query.isBlank()) {
            filtered.sortedByDescending { e -> relevance(e, f.muscle) }
        } else filtered
        LibraryUiState(loading = false, filters = f, results = results, total = all.size)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState(filters = filters.value))

    init {
        viewModelScope.launch {
            val all = catalog.exercises()
            val language = if (context.resources.configuration.locales[0].language == "ru") "ru" else "en"
            // Localized muscle and equipment names are searchable too ("ягодицы", "гантели").
            val engine = ExerciseSearch(all, language) { e ->
                e.muscles.map { context.getString(CatalogLabels.muscle(it.muscle)) } +
                    context.getString(CatalogLabels.equipment(e.equipment))
            }
            search.value = all to engine
        }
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

    fun onQueryChange(q: String) = filters.update { it.copy(query = q) }
    fun onMuscle(m: Muscle?) = filters.update { it.copy(muscle = m) }
    fun onCategory(c: String?) = filters.update { it.copy(category = c) }
    fun onEquipment(e: String?) = filters.update { it.copy(equipment = e) }
}
