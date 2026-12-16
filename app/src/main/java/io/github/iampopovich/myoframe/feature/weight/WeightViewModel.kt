package io.github.iampopovich.myoframe.feature.weight

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class WeightUiState(
    val period: WeightPeriod,
    val view: WeightView,
    /** Any entry at all (else the screen says how to add one instead of "nothing in this period"). */
    val hasAny: Boolean,
)

@HiltViewModel
class WeightViewModel @Inject constructor(
    repo: TrackerRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val period = saved.getStateFlow(KEY_PERIOD, WeightPeriod.DAYS_30)

    /** Null while loading (no empty-state flash). Today is read per emission: the screen may outlive midnight. */
    val state: StateFlow<WeightUiState?> = combine(repo.allBodyWeights, period) { all, p ->
        WeightUiState(p, weightView(all, p, LocalDate.now()), all.isNotEmpty())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(p: WeightPeriod) { saved[KEY_PERIOD] = p }

    private companion object {
        const val KEY_PERIOD = "period"
    }
}
