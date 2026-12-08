package io.github.iampopovich.myoframe.feature.body

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.bodymap.BodyMapRepository
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Body tab, "Balance" reading mode (spec 4.2): work sets per muscle over the last 7 days.
 * A prime mover counts a full set, a synergist half; warm-ups and stretches do not count.
 */
@HiltViewModel
class BodyViewModel @Inject constructor(
    val bodyMap: BodyMapRepository,
    private val repo: TrackerRepository,
    index: LibraryIndex,
) : ViewModel() {
    private val since = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    private val catalog = flow { emit(index.get().exercises.associateBy { it.id }) }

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

    suspend fun exportJson(): String = repo.exportJson()
}
