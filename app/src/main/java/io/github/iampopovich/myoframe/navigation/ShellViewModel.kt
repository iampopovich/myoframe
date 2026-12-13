package io.github.iampopovich.myoframe.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.pose.IncomingVideos
import io.github.iampopovich.myoframe.tracker.ActiveWorkout
import io.github.iampopovich.myoframe.tracker.RunningWorkout
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State of the app shell: whether a video should open Review, the running workout for the
 * mini-bar (with "Finish or discard?" when it was forgotten), and the one action of the shared "+"
 * sheet that has no screen of its own (body weight).
 */
@HiltViewModel
class ShellViewModel @Inject constructor(
    incoming: IncomingVideos,
    private val repo: TrackerRepository,
    private val active: ActiveWorkout,
    workout: WorkoutState,
) : ViewModel() {
    val hasIncomingVideo: StateFlow<Boolean> = incoming.pending
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val running: StateFlow<RunningWorkout?> = active.running
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val rest: StateFlow<WorkoutState.Rest?> = workout.rest

    fun saveWeight(kg: Double) = viewModelScope.launch { repo.putBodyWeight(kg) }

    fun finishForgotten(sessionId: Long) = viewModelScope.launch { active.finishForgotten(sessionId) }

    fun discard(sessionId: Long) = viewModelScope.launch { active.discard(sessionId) }
}
